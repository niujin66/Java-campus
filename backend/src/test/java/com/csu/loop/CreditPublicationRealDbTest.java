package com.csu.loop;

import com.csu.loop.entity.User;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.PublicationPolicyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.upload-root=target/test-upload-realdb")
@EnabledIfEnvironmentVariable(named = "DB_PASS", matches = ".+")
class CreditPublicationRealDbTest {
    @Autowired private UserMapper users;
    @Autowired private PublicationPolicyService publication;

    @Test
    @Transactional
    void studentWithLegacyNullCreditHasConsistentInitialScore() {
        User student = new User();
        student.setUsername("credit-" + UUID.randomUUID().toString().substring(0, 16));
        student.setPassword("disabled-test-account");
        student.setRole("student");
        student.setStatus(1);
        student.setAuthStatus(1);
        student.setAuthPending(0);
        users.insert(student);
        Long id = student.getId();

        assertThat(users.selectById(id).getCreditScore()).isNull();
        assertThat(users.selectByUsername(student.getUsername()).getCreditScore()).isEqualTo(100);
        assertThat(users.selectAuthStateById(id).getCreditScore()).isEqualTo(100);
        assertThat(users.selectProfileById(id).getCreditScore()).isEqualTo(100);
        publication.requireItemPublisher(id);
        users.addCreditScore(id, -15);
        assertThat(users.selectCreditScoreById(id)).isEqualTo(85);
    }
}
