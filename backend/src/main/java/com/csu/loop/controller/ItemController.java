package com.csu.loop.controller;

import com.csu.loop.dto.ItemUpdateRequest;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.service.ItemService;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.ItemDetailVO;
import com.csu.loop.vo.MyItemVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * 「闲置物品发布与管理」模块接口（B03～B07、X02）。
 *
 * <p>本类只做三件事：接收参数、取 {@link SessionUser}、把结果包成 {@link Result}。
 * <b>不注入任何 Mapper</b>，全部业务逻辑在 {@link ItemService}。
 *
 * <p>写接口（B03/B04/B05/X02）与 B06 均已由 {@code LoginInterceptor} 兜住登录与已认证学生校验，
 * 这里再显式取一次会话主体，既用于业务归属判定，也作为纵深防御。
 * B07 是公开白名单接口，未登录时以 {@code null} 主体进入，由 Service 决定可见性。
 */
@RestController
@RequestMapping("/api/item")
public class ItemController {

    private final ItemService itemService;

    public ItemController(ItemService itemService) {
        this.itemService = itemService;
    }

    /**
     * B03 发布：multipart 提交 {@code manifest}（JSON 字符串）+ 图片文件。
     *
     * <p>{@code manifest} 声明为可选，是为了让「漏传 manifest」走 {@code ItemService} 的
     * 1001 参数错误，而不是被 Spring 抛成 500。
     *
     * <p>图片 part 名同时接受手册写的 {@code files[]} 与 {@code files}：Tomcat 不会把
     * {@code files[]} 归一成 {@code files}，两边不钉死就会一边拿到 null、直接被判 2001。
     */
    @PostMapping("/publish")
    public Result<List<Long>> publish(@RequestParam(value = "manifest", required = false) String manifest,
                                      @RequestParam(value = "files", required = false) List<MultipartFile> files,
                                      @RequestParam(value = "files[]", required = false) List<MultipartFile> bracketFiles,
                                      HttpSession session) {
        SessionUser me = PermissionUtil.requireVerifiedStudent(session);
        return Result.ok(itemService.publish(me, manifest, mergeFiles(files, bracketFiles)));
    }

    /** 合并 {@code files} 与 {@code files[]} 两种 part 名的上传结果，两者都空时返回 null。 */
    private static List<MultipartFile> mergeFiles(List<MultipartFile> plain, List<MultipartFile> bracketed) {
        if (bracketed == null || bracketed.isEmpty()) {
            return plain;
        }
        if (plain == null || plain.isEmpty()) {
            return bracketed;
        }
        List<MultipartFile> merged = new ArrayList<>(plain.size() + bracketed.size());
        merged.addAll(plain);
        merged.addAll(bracketed);
        return merged;
    }

    /** B04 编辑：白名单字段更新 + 增量追加图片。 */
    @PostMapping("/update")
    public Result<Long> update(@Valid @RequestBody ItemUpdateRequest request, HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(itemService.update(me, request));
    }

    /** B05 下架：status → 4。 */
    @PostMapping("/offShelf")
    public Result<Long> offShelf(@Valid @RequestBody ItemRefRequest request, HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(itemService.offShelf(me, request.itemId()));
    }

    /** X02 逻辑删除：is_deleted → 1（绝不物理 DELETE）。 */
    @PostMapping("/delete")
    public Result<Long> delete(@Valid @RequestBody ItemRefRequest request, HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(itemService.delete(me, request.itemId()));
    }

    /** B06 我的闲置：按 status / batchKey 分页，默认每页 12 条。 */
    @GetMapping("/my")
    public Result<PageResult<MyItemVO>> my(@RequestParam(value = "status", required = false) Integer status,
                                           @RequestParam(value = "batchKey", required = false) String batchKey,
                                           PageQuery query,
                                           HttpSession session) {
        SessionUser me = PermissionUtil.requireLogin(session);
        return Result.ok(itemService.myItems(me, status, batchKey, query));
    }

    /** B07 物品详情：公开可读，待审与已下架仅本人或管理员可见。 */
    @GetMapping("/detail")
    public Result<ItemDetailVO> detail(@RequestParam(value = "id", required = false) Long id,
                                       HttpSession session) {
        return Result.ok(itemService.detail(currentUserOrNull(session), id));
    }

    /** 公开接口不能抛 1002，未登录时以 null 主体进入可见性判定。 */
    private static SessionUser currentUserOrNull(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object principal = session.getAttribute(Const.SESSION_USER);
        return principal instanceof SessionUser user ? user : null;
    }

    /** B05 / X02 的入参：{@code {"itemId": 123}}。 */
    public record ItemRefRequest(@NotNull(message = "缺少物品编号") Long itemId) {
    }
}
