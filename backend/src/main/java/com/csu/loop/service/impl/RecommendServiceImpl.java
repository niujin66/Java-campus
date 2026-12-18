package com.csu.loop.service.impl;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.RecommendMapper;
import com.csu.loop.service.RecommendService;
import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import com.csu.loop.util.SortWhitelist;
import com.csu.loop.vo.ItemSummaryVO;
import com.csu.loop.vo.RecommendResultVO;
import com.csu.loop.vo.RecommendResultVO.RecommendItemVO;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * B26 首页推荐三级实现。
 *
 * <p>第一级读取 {@code rec:user:{uid}} 并按 itemId 一次 IN 回库复核；
 * 第二级读取 {@code tag:user:{uid}} TOP5 权重召回并加权排序；
 * 第三级读取 {@code hot:item:{campus}}。任何 Redis 连接/超时异常都会落到
 * MySQL 同校区在售热门，状态固定为 {@code degraded=true}。
 *
 * <p>缓存命中后回库复核必须只做一次 IN 查询；缓存中 campus 与请求校区不一致时
 * 视为未命中，绝不跨校区复用。所有 Redis 操作经 {@link SafeRedisHelper}。
 */
@Service
public class RecommendServiceImpl implements RecommendService {

    private static final Logger log = LoggerFactory.getLogger(RecommendServiceImpl.class);

    private static final int RESULT_LIMIT = 12;
    private static final int BATCH_SIZE = 4;
    private static final int TOP_TAG_LIMIT = 5;
    private static final int TAG_RECALL_LIMIT = 50;
    private static final int HOT_LOOKAHEAD = 24;
    private static final int VIEW_COUNT_CAP = 500;
    private static final int CREDIT_CAP = 100;
    private static final int MAX_CAMPUS_LENGTH = 30;
    private static final long REC_CACHE_TTL_SECONDS = 600L;
    private static final long REC_CACHE_MAX_AGE_MILLIS = 600_000L;

    private static final double TAG_WEIGHT = 0.70D;
    private static final double HOT_WEIGHT = 0.20D;
    private static final double CREDIT_WEIGHT = 0.10D;
    private static final String REASON_PREFIX = "因为你关注 ";
    private static final String HOT_REASON = "本校区热门";

    private final ItemMapper itemMapper;
    private final RecommendMapper recommendMapper;
    private final SafeRedisHelper safeRedis;
    private final ObjectMapper objectMapper;

    public RecommendServiceImpl(ItemMapper itemMapper,
                                RecommendMapper recommendMapper,
                                SafeRedisHelper safeRedis,
                                ObjectMapper objectMapper) {
        this.itemMapper = itemMapper;
        this.recommendMapper = recommendMapper;
        this.safeRedis = safeRedis;
        this.objectMapper = objectMapper;
    }

    @Override
    public RecommendResultVO recommend(SessionUser viewer, String campus) {
        String normalizedCampus = requireCampus(campus);
        Long userId = viewer == null ? null : viewer.getUserId();
        try {
            return recommendForUser(userId, normalizedCampus);
        } catch (Exception ex) {
            // 推荐是首页增强能力，任何未预期异常都不能变成 HTTP 500。
            log.warn("B26 推荐异常已降级, campus={}, userId={}, err={}",
                    normalizedCampus, userId, ex.getMessage());
            return fallbackToDatabase(normalizedCampus);
        }
    }

    private RecommendResultVO recommendForUser(Long userId, String campus) {
        if (userId != null) {
            SafeRedisHelper.RedisRead<String> cacheRead =
                    safeRedis.getWithStatus(RedisKey.recUser(userId));
            if (cacheRead.isUnavailable()) {
                return fallbackToDatabase(campus);
            }
            String cacheJson = cacheRead.getValue();
            if (cacheJson != null && !cacheJson.isBlank()) {
                CacheSnapshot snapshot = parseSnapshot(cacheJson);
                if (snapshot != null && !snapshot.items().isEmpty() && campus.equals(snapshot.campus())) {
                    return reviewCache(snapshot, campus);
                }
            }

            SafeRedisHelper.RedisRead<Map<String, Double>> tagRead =
                    safeRedis.zRevRangeWithScores(RedisKey.tagUser(userId), 0, TOP_TAG_LIMIT - 1L);
            if (tagRead.isUnavailable()) {
                return fallbackToDatabase(campus);
            }
            List<TagScore> tags = positiveTagScores(tagRead.getValue());
            if (!tags.isEmpty()) {
                List<Candidate> candidates = recallByTags(tags, campus);
                if (!candidates.isEmpty()) {
                    List<RecommendItemVO> ranked = rankCandidates(candidates, tags);
                    if (!writeRecCache(userId, campus, ranked)) {
                        return fallbackToDatabase(campus);
                    }
                    return new RecommendResultVO(ranked, false);
                }
            }
        }
        return recommendFromHot(campus);
    }

    /**
     * 一级缓存回库复核：按缓存顺序取有效物品。主复核只调用一次 IN 查询。
     */
    private RecommendResultVO reviewCache(CacheSnapshot snapshot, String campus) {
        List<CacheItem> entries = snapshot.items();
        List<Long> ids = new ArrayList<>(entries.size());
        Set<Long> seen = new HashSet<>();
        for (CacheItem entry : entries) {
            if (entry.itemId() > 0 && seen.add(entry.itemId())) {
                ids.add(entry.itemId());
            }
        }
        Map<Long, ItemSummaryVO> byId = loadByIds(ids, campus);

        List<RecommendItemVO> items = new ArrayList<>();
        for (CacheItem entry : entries) {
            if (items.size() >= RESULT_LIMIT) {
                break;
            }
            ItemSummaryVO row = byId.get(entry.itemId());
            if (row == null) {
                continue;
            }
            items.add(toRecommendItem(row, normalizeReason(entry.reason())));
        }

        if (items.size() >= BATCH_SIZE) {
            return new RecommendResultVO(items, false);
        }

        // 主复核后不足 4 条，按规则从同校区 hot 补位；补位是额外的批量 IN 查询，不逐条 SELECT。
        HotLoad hot = loadHot(campus, HOT_LOOKAHEAD);
        if (hot.isUnavailable()) {
            return fallbackToDatabase(campus);
        }
        Set<Long> existing = new HashSet<>();
        for (RecommendItemVO item : items) {
            if (item.getId() != null) {
                existing.add(item.getId());
            }
        }
        for (ItemSummaryVO row : hot.items()) {
            if (items.size() >= BATCH_SIZE) {
                break;
            }
            if (row.getId() != null && existing.add(row.getId())) {
                items.add(toRecommendItem(row, HOT_REASON));
            }
        }
        if (items.isEmpty()) {
            // 缓存内物品全部失效且 hot 也无可用补位，才回到最终 MySQL 兜底。
            return fallbackToDatabase(campus);
        }
        // 同校区本来就不足 4 件时允许返回实际条数，这属于正常数据状态，不算降级。
        return new RecommendResultVO(items, false);
    }

    /**
     * 二级：TOP5 标签召回。每个标签一条固定 SQL，最多 5 条；一条标签 SQL 不使用 IN。
     */
    private List<Candidate> recallByTags(List<TagScore> tags, String campus) {
        Map<Long, Candidate> byId = new LinkedHashMap<>();
        for (TagScore tag : tags) {
            List<ItemSummaryVO> rows = recommendMapper.selectByTag(
                    campus, tag.tag(), escapeLike(tag.tag()), TAG_RECALL_LIMIT);
            if (rows == null) {
                continue;
            }
            for (ItemSummaryVO row : rows) {
                if (row == null || row.getId() == null) {
                    continue;
                }
                Candidate candidate = byId.computeIfAbsent(row.getId(),
                        id -> new Candidate(row));
                candidate.addTag(tag.tag(), tag.weight());
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<RecommendItemVO> rankCandidates(List<Candidate> candidates, List<TagScore> tags) {
        double topWeight = 0D;
        for (TagScore tag : tags) {
            topWeight = Math.max(topWeight, tag.weight());
        }
        double denominator = Math.max(topWeight, 1e-9D);

        for (Candidate candidate : candidates) {
            double affinity = Math.min(1D, candidate.matchedWeight() / denominator);
            int viewCount = candidate.item().getViewCount() == null
                    ? 0 : Math.max(0, candidate.item().getViewCount());
            int credit = candidate.item().getOwnerCredit() == null
                    ? 0 : Math.max(0, Math.min(CREDIT_CAP, candidate.item().getOwnerCredit()));
            double hotness = Math.min(VIEW_COUNT_CAP, viewCount) / (double) VIEW_COUNT_CAP;
            double creditRatio = credit / (double) CREDIT_CAP;
            candidate.setScore(TAG_WEIGHT * affinity + HOT_WEIGHT * hotness + CREDIT_WEIGHT * creditRatio);
        }

        candidates.sort((left, right) -> {
            int byScore = Double.compare(right.score(), left.score());
            if (byScore != 0) {
                return byScore;
            }
            long rightId = right.item().getId() == null ? 0L : right.item().getId();
            long leftId = left.item().getId() == null ? 0L : left.item().getId();
            return Long.compare(rightId, leftId);
        });

        List<RecommendItemVO> ranked = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (ranked.size() >= RESULT_LIMIT) {
                break;
            }
            ranked.add(toRecommendItem(candidate.item(), candidate.reason()));
        }
        return ranked;
    }

    /**
     * 三级：hot 正常取到内容时 degraded=false；hot 为空或不可用时进入最终 MySQL 兜底。
     */
    private RecommendResultVO recommendFromHot(String campus) {
        HotLoad hot = loadHot(campus, HOT_LOOKAHEAD);
        if (hot.isUnavailable() || hot.items().isEmpty()) {
            return fallbackToDatabase(campus);
        }
        List<RecommendItemVO> items = new ArrayList<>();
        for (ItemSummaryVO row : hot.items()) {
            if (items.size() >= RESULT_LIMIT) {
                break;
            }
            items.add(toRecommendItem(row, HOT_REASON));
        }
        return new RecommendResultVO(items, false);
    }

    /**
     * 读取同校区热门并批量回库复核。返回对象的 unavailable 单独表示 Redis 故障，
     * 正常空列表与故障不能混淆。
     */
    private HotLoad loadHot(String campus, int maxIds) {
        SafeRedisHelper.RedisRead<List<String>> hotRead = safeRedis.zRevRangeWithStatus(
                RedisKey.hotItem(campus), 0, Math.max(0, maxIds - 1L));
        if (hotRead.isUnavailable()) {
            return HotLoad.unavailable();
        }
        List<Long> ids = parseIds(hotRead.getValue());
        if (ids.isEmpty()) {
            return HotLoad.of(Collections.emptyList());
        }
        Map<Long, ItemSummaryVO> byId = loadByIds(ids, campus);
        List<ItemSummaryVO> items = new ArrayList<>();
        for (Long id : ids) {
            ItemSummaryVO row = byId.get(id);
            if (row != null) {
                items.add(row);
                if (items.size() >= RESULT_LIMIT) {
                    break;
                }
            }
        }
        return HotLoad.of(items);
    }

    /**
     * 一次 IN 批量复核：只保留 status=1、is_deleted=0、同校区且仍公开可见的物品。
     * 这是缓存/hot 读取后的唯一逐项库内复核入口，禁止改成循环单查。
     */
    private Map<Long, ItemSummaryVO> loadByIds(List<Long> ids, String campus) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<ItemSummaryVO> rows = itemMapper.selectOnSaleByIds(ids, campus, SortWhitelist.resolveItemSort("hot"));
        Map<Long, ItemSummaryVO> byId = new HashMap<>();
        if (rows != null) {
            for (ItemSummaryVO row : rows) {
                if (row != null && row.getId() != null) {
                    byId.put(row.getId(), row);
                }
            }
        }
        return byId;
    }

    /**
     * 最终 MySQL 兜底。无论成功还是失败都置 degraded=true；失败时返回空列表而不是 500。
     */
    private RecommendResultVO fallbackToDatabase(String campus) {
        try {
            List<ItemSummaryVO> rows = itemMapper.selectHotPage(
                    campus, 0, RESULT_LIMIT, SortWhitelist.resolveItemSort("hot"));
            List<RecommendItemVO> items = new ArrayList<>();
            if (rows != null) {
                for (ItemSummaryVO row : rows) {
                    if (row != null) {
                        items.add(toRecommendItem(row, HOT_REASON));
                    }
                    if (items.size() >= RESULT_LIMIT) {
                        break;
                    }
                }
            }
            return new RecommendResultVO(items, true);
        } catch (Exception ex) {
            log.warn("B26 MySQL 兜底失败，返回空推荐, campus={}, err={}", campus, ex.getMessage());
            return new RecommendResultVO(Collections.emptyList(), true);
        }
    }

    private boolean writeRecCache(Long userId, String campus, List<RecommendItemVO> items) {
        try {
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("campus", campus);
            root.put("cachedAt", System.currentTimeMillis());
            List<Map<String, Object>> cachedItems = new ArrayList<>(items.size());
            for (RecommendItemVO item : items) {
                Map<String, Object> cached = new LinkedHashMap<>();
                cached.put("itemId", item.getId());
                cached.put("reason", normalizeReason(item.getReason()));
                cachedItems.add(cached);
            }
            root.put("items", cachedItems);
            String json = objectMapper.writeValueAsString(root);
            return safeRedis.setExWithStatus(RedisKey.recUser(userId), json, REC_CACHE_TTL_SECONDS);
        } catch (Exception ex) {
            log.warn("B26 推荐缓存写入失败, userId={}, campus={}, err={}", userId, campus, ex.getMessage());
            return false;
        }
    }

    private CacheSnapshot parseSnapshot(String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            if (root == null || !root.isObject()) {
                return null;
            }
            JsonNode campusNode = root.get("campus");
            if (campusNode == null || !campusNode.isTextual() || campusNode.asText().isBlank()) {
                return null;
            }
            JsonNode cachedAtNode = root.get("cachedAt");
            if (cachedAtNode == null || !cachedAtNode.isNumber()) {
                return null;
            }
            long cachedAt = cachedAtNode.asLong();
            long age = System.currentTimeMillis() - cachedAt;
            if (age < 0 || age > REC_CACHE_MAX_AGE_MILLIS) {
                return null;
            }
            JsonNode itemsNode = root.get("items");
            if (itemsNode == null || !itemsNode.isArray()) {
                return null;
            }
            List<CacheItem> items = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (JsonNode itemNode : itemsNode) {
                if (!itemNode.isObject() || items.size() >= RESULT_LIMIT) {
                    continue;
                }
                JsonNode idNode = itemNode.get("itemId");
                if (idNode == null || !idNode.isIntegralNumber()) {
                    continue;
                }
                long itemId = idNode.asLong();
                if (itemId <= 0 || !seen.add(itemId)) {
                    continue;
                }
                String reason = itemNode.path("reason").asText("");
                items.add(new CacheItem(itemId, normalizeReason(reason)));
            }
            return new CacheSnapshot(campusNode.asText().strip(), cachedAt, items);
        } catch (Exception ex) {
            log.debug("B26 推荐缓存解析失败按未命中处理: {}", ex.getMessage());
            return null;
        }
    }

    private static List<TagScore> positiveTagScores(Map<String, Double> weights) {
        if (weights == null || weights.isEmpty()) {
            return Collections.emptyList();
        }
        List<TagScore> scores = new ArrayList<>();
        for (Map.Entry<String, Double> entry : weights.entrySet()) {
            if (scores.size() >= TOP_TAG_LIMIT) {
                break;
            }
            String tag = entry.getKey() == null ? "" : entry.getKey().strip();
            double weight = entry.getValue() == null ? 0D : entry.getValue();
            if (!tag.isEmpty() && Double.isFinite(weight) && weight > 0D) {
                scores.add(new TagScore(tag, weight));
            }
        }
        return scores;
    }

    private static List<Long> parseIds(List<String> members) {
        if (members == null || members.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> ids = new HashSet<>();
        List<Long> ordered = new ArrayList<>();
        for (String member : members) {
            if (member == null) {
                continue;
            }
            String text = member.strip();
            if (text.isEmpty()) {
                continue;
            }
            try {
                long id = Long.parseLong(text);
                if (id > 0 && ids.add(id)) {
                    ordered.add(id);
                }
            } catch (NumberFormatException ignored) {
                // Redis 脏成员忽略，绝不让单个脏值阻断整批推荐。
            }
        }
        return ordered;
    }

    private static RecommendItemVO toRecommendItem(ItemSummaryVO source, String reason) {
        RecommendItemVO target = new RecommendItemVO();
        BeanUtils.copyProperties(source, target);
        target.setReason(normalizeReason(reason));
        return target;
    }

    private static String normalizeReason(String reason) {
        return reason == null || reason.isBlank() ? HOT_REASON : reason.strip();
    }

    private static String requireCampus(String campus) {
        if (campus == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "缺少校区参数");
        }
        String normalized = campus.strip();
        if (normalized.isEmpty() || normalized.length() > MAX_CAMPUS_LENGTH) {
            throw new BizException(ErrorCode.PARAM_ERROR, "校区参数不合法");
        }
        return normalized;
    }

    /** 与 ItemQueryServiceImpl 相同口径转义 LIKE 通配符，避免标签中的 %/_ 改变召回范围。 */
    private static String escapeLike(String keyword) {
        StringBuilder escaped = new StringBuilder(keyword.length() + 8);
        for (int i = 0; i < keyword.length(); i++) {
            char ch = keyword.charAt(i);
            if (ch == '\\' || ch == '%' || ch == '_') {
                escaped.append('\\');
            }
            escaped.append(ch);
        }
        return escaped.toString();
    }

    private record CacheItem(long itemId, String reason) {
    }

    private record CacheSnapshot(String campus, long cachedAt, List<CacheItem> items) {
    }

    private record TagScore(String tag, double weight) {
    }

    private static final class Candidate {

        private final ItemSummaryVO item;
        private final Map<String, Double> matchedTags = new LinkedHashMap<>();
        private double matchedWeight;
        private double score;
        private double strongestTagWeight;
        private String reason = HOT_REASON;

        private Candidate(ItemSummaryVO item) {
            this.item = item;
        }

        private void addTag(String tag, double weight) {
            matchedTags.put(tag, weight);
            matchedWeight += weight;
            if (weight > strongestTagWeight) {
                strongestTagWeight = weight;
                reason = REASON_PREFIX + tag;
            }
        }

        private ItemSummaryVO item() {
            return item;
        }

        private double matchedWeight() {
            return matchedWeight;
        }

        private double score() {
            return score;
        }

        private void setScore(double score) {
            this.score = score;
        }

        private String reason() {
            return reason;
        }
    }

    private static final class HotLoad {

        private final boolean unavailable;
        private final List<ItemSummaryVO> items;

        private HotLoad(boolean unavailable, List<ItemSummaryVO> items) {
            this.unavailable = unavailable;
            this.items = items;
        }

        private static HotLoad unavailable() {
            return new HotLoad(true, Collections.emptyList());
        }

        private static HotLoad of(List<ItemSummaryVO> items) {
            return new HotLoad(false, items);
        }

        private boolean isUnavailable() {
            return unavailable;
        }

        private List<ItemSummaryVO> items() {
            return items;
        }
    }
}
