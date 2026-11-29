package com.csu.loop.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 同源可执行 JAR 下的前端 SPA 路由回退控制器。
 * 仅转发不含扩展名且首段非 /api、/upload、/error 的前端路由到 /index.html；
 * /api/** 不存在的路由交由 Spring MVC 抛出 NoResourceFoundException 并返回 JSON 404。
 */
@Controller
public class SpaForwardController {

    @GetMapping({
            "/{p1:^(?!api$|upload$|error$)[^\\.]+}",
            "/{p1:^(?!api$|upload$|error$)[^\\.]+}/{p2:[^\\.]+}",
            "/{p1:^(?!api$|upload$|error$)[^\\.]+}/{p2:[^\\.]+}/{p3:[^\\.]+}"
    })
    public String forwardSpa() {
        return "forward:/index.html";
    }
}
