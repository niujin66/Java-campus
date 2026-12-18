package com.csu.loop.service;

import com.csu.loop.dto.order.OrderAppointDTO;
import com.csu.loop.dto.order.OrderVerifyDTO;
import com.csu.loop.vo.OrderDetailVO;
import com.csu.loop.vo.OrderQrCodeVO;
import com.csu.loop.vo.OrderVerifyResultVO;
import com.csu.loop.vo.SessionUser;

/**
 * 预约面交与扫码核销业务接口契约（B29、B30、B31）。
 *
 * <p>契约真源：{@code docs/03-设计/03-01_..._概要设计_V1.5.docx} 第四章 B29/B30/B31 与
 * 关键接口详述「5、改约与扫码」表；实现口径冻结于
 * {@code docs/04-实现/04-10_预约面交与扫码核销模块_B29-B31_接口与实现契约_本阶段.md}。</p>
 */
public interface AppointService {

    /**
     * B29 提交预约 / 改约（{@code 1 已确认} 或 {@code 2 待面交} → {@code 2 待面交}）。
     *
     * <p>带 {@code expectedVersion} 乐观锁：版本不符抛 2017；成功后版本 +1、生成新核销令牌并整体覆写
     * {@code verify_code}，因此上一版本二维码立即失效（旧码核销落 2011）。</p>
     */
    OrderDetailVO appoint(OrderAppointDTO dto, SessionUser actor);

    /** B31 取当前版本核销码与二维码（仅本单双方；未预约 2005，已结束 2012）。 */
    OrderQrCodeVO qrCode(Long orderId, SessionUser actor);

    /** B30 现场核销（{@code 2 待面交} → {@code 3 已完成}）；重复扫当前码幂等回显，不重复计分。 */
    OrderVerifyResultVO verify(OrderVerifyDTO dto, SessionUser actor);
}
