package com.csu.loop;

import com.csu.loop.entity.User;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CreditModerationApiTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private UserMapper users;

    @Test
    void completedOrdersReviewEntryRequiresValidPagination() throws Exception {
        mvc.perform(get("/api/review/orders").session(session(5L, "student")).param("page", "invalid"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void newRoutesValidateTheContractAndProtectPrivateOperations() throws Exception {
        var admin = session(2L, "admin");
        var student = session(5L, "student");
        mvc.perform(get("/api/review/list")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
        mvc.perform(get("/api/credit/log")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/report/list").session(student)).andExpect(status().isForbidden());
        mvc.perform(post("/api/credit/appeal").session(student).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        for (String path : new String[]{"/api/report/create", "/api/credit/appeal", "/api/review/submit", "/api/credit/publish-check"}) {
            mvc.perform(post(path).session(student).header(Const.CSRF_HEADER, "test")
                            .contentType("application/json").content("{}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        }
        for (String path : new String[]{"/api/admin/report/handle", "/api/admin/dict/category"}) {
            mvc.perform(post(path).session(admin).header(Const.CSRF_HEADER, "test")
                            .contentType("application/json").content("{}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        }
    }

    private MockHttpSession session(Long id, String role) {
        var account = new User();
        account.setId(id);
        account.setUsername(role);
        account.setRole(role);
        account.setStatus(1);
        account.setAuthStatus(1);
        when(users.selectAuthStateById(id)).thenReturn(account);
        var session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(id, role, null, role, null, 1, 1));
        session.setAttribute(Const.SESSION_CSRF, "test");
        return session;
    }
}
