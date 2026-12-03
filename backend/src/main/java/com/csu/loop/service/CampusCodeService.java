package com.csu.loop.service;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.util.RedisKey;
import com.csu.loop.util.SafeRedisHelper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class CampusCodeService {

    public static final int EXPIRES_IN_SECONDS = 300;
    private static final String COOLDOWN_SECONDS = "60";
    private static final int MAX_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final RedisScript<Long> REMAINING_MILLIS =
            RedisScript.of("return redis.call('PTTL', KEYS[1])", Long.class);

    private static final RedisScript<Long> ISSUE = RedisScript.of("""
            local current = redis.call('GET', KEYS[1])
            if current and current:match('^([^|]+)|') ~= ARGV[5] then return 0 end
            if not redis.call('SET', KEYS[2], ARGV[2], 'EX', ARGV[3], 'NX') then return 0 end
            redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[4])
            return 1
            """, Long.class);

    private static final RedisScript<Long> CONSUME = RedisScript.of("""
            local current = redis.call('GET', KEYS[1])
            if not current then return 0 end

            local account, email, code, nonce, tries = current:match('^([^|]+)|([^|]+)|([^|]+)|([^|]+)|(%d+)$')
            if account ~= ARGV[1] or email ~= ARGV[2] then return 0 end
            if code == ARGV[3] then
                redis.call('DEL', KEYS[1])
                return 1
            end

            local ttl = redis.call('PTTL', KEYS[1])
            if tonumber(tries) > 1 and ttl > 0 then
                local value = table.concat({account, email, code, nonce, tonumber(tries) - 1}, '|')
                redis.call('PSETEX', KEYS[1], ttl, value)
            else
                redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private static final RedisScript<Long> CANCEL = RedisScript.of("""
            local current = redis.call('GET', KEYS[1])
            if current and current:sub(1, string.len(ARGV[1])) == ARGV[1] then
                redis.call('DEL', KEYS[1])
            end
            if redis.call('GET', KEYS[2]) == ARGV[2] then redis.call('DEL', KEYS[2]) end
            return 1
            """, Long.class);

    private final SafeRedisHelper redis;
    private final ObjectProvider<JavaMailSender> mailProvider;
    private final String senderAddress;

    public CampusCodeService(SafeRedisHelper redis, ObjectProvider<JavaMailSender> mailProvider,
                             @Value("${spring.mail.username:}") String senderAddress) {
        this.redis = redis;
        this.mailProvider = mailProvider;
        this.senderAddress = senderAddress;
    }

    private static String cooldownKey(Long studentId) {
        return "verify:cooldown:" + studentId;
    }

    public long remainingSeconds(Long studentId) {
        Long millis = redis.eval(REMAINING_MILLIS, List.of(cooldownKey(studentId)));
        if (millis == null || millis == -1L) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "验证码服务暂不可用");
        }
        return millis <= 0 ? 0 : 1 + (millis - 1) / 1000;
    }

    public void issue(Long studentId, String studentNo, String email) {
        JavaMailSender mail = mailProvider.getIfAvailable();
        if (mail == null || senderAddress.isBlank()) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "校园邮箱服务未配置");
        }

        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        String nonce = UUID.randomUUID().toString();
        String challenge = studentId + "|" + email + "|" + code + "|" + nonce + "|";
        List<String> keys = List.of(RedisKey.verifyCode(studentNo), cooldownKey(studentId));
        Long issued = redis.eval(ISSUE, keys, challenge + MAX_ATTEMPTS, nonce, COOLDOWN_SECONDS,
                String.valueOf(EXPIRES_IN_SECONDS), studentId.toString());
        if (issued == null) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "验证码服务暂不可用");
        }
        if (issued == 0L) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "验证码发送过于频繁，请稍后重试");
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(senderAddress);
        message.setTo(email);
        message.setSubject("Campus Loop 校园邮箱验证码");
        message.setText("您的校园邮箱验证码为 " + code + "，5 分钟内有效。");
        try {
            mail.send(message);
        } catch (MailException ex) {
            redis.eval(CANCEL, keys, challenge, nonce);
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "校园邮箱投递失败，请稍后重试");
        }
    }

    public void consume(Long studentId, String studentNo, String email, String code) {
        Long result = redis.eval(CONSUME, List.of(RedisKey.verifyCode(studentNo)), studentId.toString(), email, code);
        if (result == null) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "验证码服务暂不可用");
        }
        if (result != 1L) {
            throw new BizException(ErrorCode.PARAM_ERROR, "验证码不正确或已过期");
        }
    }
}
