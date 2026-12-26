package com.csu.loop;

import com.csu.loop.entity.Category;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.FileService;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CreditModerationApiTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private UserMapper users;
    @MockitoBean private CategoryMapper categories;
    @MockitoBean private ItemMapper items;
    @MockitoBean private FileService files;
    @MockitoBean(name = "transactionManager") private PlatformTransactionManager transactions;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rechecksPublicationAfterStagingImagesAndCleansThemUp(boolean restricted) throws Exception {
        var student = session(5L, "student");
        when(users.selectCreditScoreById(5L)).thenReturn(60);
        when(categories.selectVisibleById(101L)).thenReturn(new Category());
        var paths = List.of("/upload/item/test.png");
        when(files.saveBatchImages(any(), any())).thenAnswer(call -> {
            // 上传前仍有资格，暂存完成时管理员已限制发布，或因扣分跌破门槛。
            if (restricted) when(users.hasPublishRestriction(5L)).thenReturn(true);
            else when(users.selectCreditScoreById(5L)).thenReturn(59);
            return List.of(paths);
        });
        mvc.perform(multipart("/api/item/publish").file("files", new byte[]{1})
                        .param("manifest", """
                                {"items":[{"title":"联调复核教材","categoryId":101,
                                  "tradeMode":"exchange","imageCount":1,"price":0}]}
                                """)
                        .session(student).header(Const.CSRF_HEADER, "test"))
                .andExpect(status().is(restricted ? 403 : 409))
                .andExpect(jsonPath("$.code").value(restricted ? 1003 : 2005));
        verify(items, never()).insert(any());
        verify(files).deleteQuietly(paths);
    }

    @Test
    void publishRestrictionAppliesToExistingSessionButStillAllowsAppeal() throws Exception {
        var student = session(5L, "student");
        when(users.selectCreditScoreById(5L)).thenReturn(60);
        when(users.hasPublishRestriction(5L)).thenReturn(true);
        mvc.perform(multipart("/api/item/publish").param("manifest", "{\"items\":[]}")
                        .session(student).header(Const.CSRF_HEADER, "test"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(1003));
        // 仍能进入申诉的参数校验，不应把限制发布扩大为禁用账号。
        mvc.perform(post("/api/credit/appeal").session(student).header(Const.CSRF_HEADER, "test")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
    }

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
