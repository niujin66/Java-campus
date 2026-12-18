package com.csu.loop.service;

import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 用户兴趣标签权重维护。
 *
 * <p>标签只来自物品分类名与标题命中的校内高频词；不使用离线模型，也不在异步线程中
 * 读取请求上下文。写入统一使用 {@code ZINCRBY tag:user:{uid}} 并续期 30 天。
 * 标签权重更新后删除本人推荐缓存，保证下一次 B26 能立即感知新的兴趣。
 */
@Service
public class TagWeightService {

    private static final Logger log = LoggerFactory.getLogger(TagWeightService.class);

    private static final Duration TAG_TTL = Duration.ofDays(30);

    /**
     * 校内二手场景的只读高频词表（不训练模型、不引入外部词库依赖）。
     * 命中后按归一化后的词写入标签，与分类名标签一起去重。
     */
    private static final List<String> CAMPUS_HOT_WORDS = List.of(
            "考研数学", "考研英语", "考研政治", "考研专业课", "考研资料",
            "高等数学", "高数", "线性代数", "线代", "概率论", "大学英语",
            "四六级", "四级", "六级", "雅思", "托福",
            "教材", "课本", "真题", "笔记", "复习资料", "习题册", "词典",
            "ipad", "kindle", "耳机", "键盘", "鼠标", "显示器", "相机", "镜头",
            "台灯", "电风扇", "收纳", "自行车", "吉他", "篮球", "跑鞋",
            "双肩包", "行李箱", "充电器", "路由器"
    );

    private final SafeRedisHelper safeRedis;

    public TagWeightService(SafeRedisHelper safeRedis) {
        this.safeRedis = safeRedis;
    }

    /**
     * 异步累加用户标签权重并刷新 30 天 TTL。
     *
     * <p>任何失败都只记日志；不抛异常、不阻塞详情/收藏/发布主流程。
     * 同步调用方已经取得 userId 与标签快照，异步线程内不读取 RequestContextHolder。
     *
     * @param userId 行为发生者；为空或非正数时忽略
     * @param tags   原始标签集合；方法内部会再次归一化、去重
     * @param delta  权重增量（浏览 1、收藏 3、审核通过 5）
     */
    @Async("asyncExecutor")
    public void touch(Long userId, Collection<String> tags, int delta) {
        try {
            if (userId == null || userId <= 0 || delta <= 0 || tags == null || tags.isEmpty()) {
                return;
            }
            Set<String> normalizedTags = normalizeTags(tags);
            if (normalizedTags.isEmpty()) {
                return;
            }
            String tagKey = RedisKey.tagUser(userId);
            for (String tag : normalizedTags) {
                safeRedis.zIncrByWithTtl(tagKey, tag, delta, TAG_TTL);
            }
            // 新的浏览/收藏/审核行为已经改变画像，不能继续命中旧的推荐候选。
            safeRedis.delete(RedisKey.recUser(userId));
        } catch (Exception ex) {
            log.warn("标签权重异步累加失败已忽略, userId={}, err={}", userId, ex.getMessage());
        }
    }

    /**
     * 由物品分类名与标题生成标签来源。
     *
     * <p>分类名作为一个标签；标题按校内高频词表做包含匹配。标题/词表均先按统一口径
     * 归一化，输出再做一次去重。
     */
    public List<String> resolveTags(String categoryName, String title) {
        Set<String> tags = new LinkedHashSet<>();
        String categoryTag = normalizeTag(categoryName);
        if (!categoryTag.isEmpty()) {
            tags.add(categoryTag);
        }
        String normalizedTitle = normalizeTag(title);
        if (!normalizedTitle.isEmpty()) {
            for (String word : CAMPUS_HOT_WORDS) {
                String normalizedWord = normalizeTag(word);
                if (!normalizedWord.isEmpty() && normalizedTitle.contains(normalizedWord)) {
                    tags.add(normalizedWord);
                }
            }
        }
        return new ArrayList<>(tags);
    }

    /**
     * 归一化口径：trim、全角转半角、英文小写。
     *
     * <p>当前分支没有可复用的 SkillMatcher；这里先按约定实现同一口径，
     * 后续模块合入后可抽成公共方法而不改变调用方签名。
     */
    private static Set<String> normalizeTags(Collection<String> tags) {
        Set<String> result = new LinkedHashSet<>();
        for (String tag : tags) {
            String normalized = normalizeTag(tag);
            if (!normalized.isEmpty()) {
                result.add(normalized);
            }
        }
        return result;
    }

    private static String normalizeTag(String raw) {
        if (raw == null) {
            return "";
        }
        String stripped = raw.strip();
        StringBuilder normalized = new StringBuilder(stripped.length());
        for (int i = 0; i < stripped.length(); i++) {
            char ch = stripped.charAt(i);
            if (ch == '\u3000') {
                normalized.append(' ');
            } else if (ch >= '\uFF01' && ch <= '\uFF5E') {
                normalized.append((char) (ch - 0xFEE0));
            } else {
                normalized.append(ch);
            }
        }
        return normalized.toString().strip().toLowerCase(Locale.ROOT);
    }
}
