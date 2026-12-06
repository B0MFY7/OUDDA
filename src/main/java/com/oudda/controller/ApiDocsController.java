package com.oudda.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * صفحة توثيق الـAPI — DR-078 (الدفعة 7): تعرض openapi.json بصيغة
 * مقروءة داخل التطبيق. الصفحة نفسها عامة (بلا بيانات)؛ واستدعاء
 * المسارات يتطلب مصادقة Basic وصلاحياتها.
 */
@Controller
public class ApiDocsController {

    @GetMapping("/api/v1/docs")
    public String docs() {
        return "api/docs";
    }
}
