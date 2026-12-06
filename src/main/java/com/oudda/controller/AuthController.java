package com.oudda.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * صفحة الدخول — FR-001…FR-004.
 * المصادقة نفسها يديرها Spring Security (نموذج /login)؛ هذه الصفحة عرض فقط.
 */
@Controller
public class AuthController {

    @GetMapping("/login")
    public String login() {
        return "login";
    }
}
