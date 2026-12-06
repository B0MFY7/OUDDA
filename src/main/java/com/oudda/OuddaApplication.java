package com.oudda;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * عُدّة (OUDDA) — نظام إدارة الأصول والمعدات وتتبعها.
 * إعادة بناء بلغة Java حسب SRS حزمة Zeref Tools 17 نوفمبر 2026
 * (NFR-078 لغة Java، NFR-068 بيئة Java Web، عربية RTL إلزامية NFR-035).
 */
@SpringBootApplication
public class OuddaApplication {

    public static void main(String[] args) {
        SpringApplication.run(OuddaApplication.class, args);
    }
}
