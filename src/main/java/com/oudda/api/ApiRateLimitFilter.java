package com.oudda.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * حد الطلبات للـAPI — DR-082 (الدفعة 7): 100 طلب في الدقيقة لكل
 * مستخدم مصدّق (أو لكل عنوان IP قبل المصادقة)، وبعدها 429 مع جسم
 * خطأ موحد (DR-080) وترويسة Retry-After. حدّ ثابت موثق في الإصدار
 * الأول — DR-082 لا يسمّي رقماً، فالرقم 100/دقيقة قرار تنفيذي موثق
 * قابل للتغيير من الإعدادات لاحقاً.
 * المرشح ليس مكوّناً مسجلاً في سلسلة السيرفلت العامة عمداً — يُسجَّل
 * حبةً في SecurityConfig وتُضاف إلى سلسلة الـAPI فقط، حتى لا يُقيَّد
 * الويب العادي.
 */
public class ApiRateLimitFilter extends OncePerRequestFilter {

    public static final int MAX_REQUESTS_PER_MINUTE = 100;

    private static final long WINDOW_MS = 60_000L;

    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String key = request.getUserPrincipal() != null
                ? "user:" + request.getUserPrincipal().getName()
                : "ip:" + request.getRemoteAddr();
        long now = System.currentTimeMillis();
        Deque<Long> bucket = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        boolean limited;
        synchronized (bucket) {
            while (!bucket.isEmpty() && now - bucket.peekFirst() > WINDOW_MS) {
                bucket.pollFirst();
            }
            if (bucket.size() >= MAX_REQUESTS_PER_MINUTE) {
                limited = true;
            } else {
                bucket.addLast(now);
                limited = false;
            }
        }
        if (limited) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType("application/json; charset=UTF-8");
            response.getWriter().write(
                    "{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"تجاوزت حد الطلبات (100 في الدقيقة) — أعد المحاولة بعد دقيقة\"}}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    /** للاختبارات: تصفير العدّادات. */
    public void reset() {
        buckets.clear();
    }
}
