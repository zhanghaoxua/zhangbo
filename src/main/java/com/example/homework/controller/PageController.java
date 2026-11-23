package com.example.homework.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** 根路径跳转到登录页 */
@Controller
public class PageController {
    @GetMapping("/")
    public String index() {
        return "redirect:/login.html";
    }
}
