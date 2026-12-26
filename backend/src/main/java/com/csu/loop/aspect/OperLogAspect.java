package com.csu.loop.aspect;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.OperLogMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.MaskUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

@Aspect
@Component
public class OperLogAspect {
    private static final Logger logger = LoggerFactory.getLogger(OperLogAspect.class);
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final OperLogMapper logs;
    private final Executor executor;

    public OperLogAspect(OperLogMapper logs, @Qualifier("auditExecutor") Executor executor) {
        this.logs = logs;
        this.executor = executor;
    }

    @Around(value = "@annotation(action)", argNames = "call,action")
    public Object record(ProceedingJoinPoint call, OperLog action) throws Throwable {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return call.proceed();
        }
        HttpServletRequest request = attributes.getRequest();
        HttpSession session = request.getSession(false);
        SessionUser actor = session == null ? null : (SessionUser) session.getAttribute(Const.SESSION_USER);
        long started = System.nanoTime();
        int code = ErrorCode.SYSTEM_ERROR.getCode();
        try {
            Object outcome = call.proceed();
            code = outcome instanceof Result<?> result ? result.getCode() : ErrorCode.OK.getCode();
            return outcome;
        } catch (BizException failure) {
            code = failure.getErrorCode().getCode();
            throw failure;
        } finally {
            enqueue(action, actor, request.getRemoteAddr(), started, code);
        }
    }

    private void enqueue(OperLog action, SessionUser actor, String ip, long started, int code) {
        var entry = new com.csu.loop.entity.OperLog();
        if (actor != null) {
            entry.setUserId(actor.getUserId());
            entry.setUserName(actor.getUsername());
            entry.setRole(actor.getRole());
        }
        entry.setOperType(action.type());
        entry.setOperDesc(action.desc());
        entry.setOperTime(LocalDateTime.now(SHANGHAI));
        entry.setIpAddress(MaskUtil.maskIp(ip));
        entry.setDurationMs((int) Math.min(Integer.MAX_VALUE, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)));
        entry.setResultCode(code);
        try {
            executor.execute(() -> {
                try {
                    logs.insert(entry);
                } catch (RuntimeException failure) {
                    logger.warn("审计日志写入失败，动作 {}，错误类型 {}", action.type(),
                            failure.getClass().getSimpleName());
                }
            });
        } catch (RuntimeException failure) {
            logger.warn("审计日志提交失败，动作 {}，错误类型 {}", action.type(), failure.getClass().getSimpleName());
        }
    }
}
