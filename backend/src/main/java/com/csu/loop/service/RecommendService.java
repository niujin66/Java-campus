package com.csu.loop.service;

import com.csu.loop.vo.RecommendResultVO;
import com.csu.loop.vo.SessionUser;

/**
 * B26 首页推荐服务。
 */
public interface RecommendService {

    /**
     * 计算/读取同校区推荐。
     *
     * @param viewer 当前登录用户，未登录传 {@code null}
     * @param campus 请求校区（必填）
     * @return 候选列表与降级标记；Redis 异常不会从这里抛成 500
     */
    RecommendResultVO recommend(SessionUser viewer, String campus);
}
