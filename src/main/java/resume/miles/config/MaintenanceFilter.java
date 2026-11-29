package resume.miles.config;

import java.io.IOException;

import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import resume.miles.systemsetting.service.SystemSettingService;

/**
 * Blocks non-tester mobile API traffic with HTTP 503 when Customer App maintenance mode is enabled.
 * Instantiated inside SecurityConfig (without @Component) so it runs strictly after JwtAuthenticationFilter.
 */
public class MaintenanceFilter extends OncePerRequestFilter {

    private final SystemSettingService systemSettingService;

    public MaintenanceFilter(SystemSettingService systemSettingService) {
        this.systemSettingService = systemSettingService;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (path == null) {
            return true;
        }
        return path.startsWith("/api/admin/")
                || path.startsWith("/api/goodmood/superadmin/")
                || path.startsWith("/api/auth/")
                || path.startsWith("/api/user/register")
                || path.startsWith("/api/health-check")
                || path.startsWith("/actuator/")
                || path.startsWith("/public/")
                || path.startsWith("/static/")
                || path.startsWith("/uploads/")
                || path.equals("/error");
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        if (!systemSettingService.isMaintenanceMode()) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()) {
            boolean isAdmin = auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority()));
            if (isAdmin) {
                filterChain.doFilter(request, response);
                return;
            }
            Object principal = auth.getPrincipal();
            if (principal instanceof JwtUserDetails userDetails && userDetails.getId() != null) {
                if (systemSettingService.isTesterUserId(userDetails.getId())) {
                    filterChain.doFilter(request, response);
                    return;
                }
            }
        }

        String title = escapeJson(systemSettingService.getMaintenanceTitle());
        String message = escapeJson(systemSettingService.getMaintenanceMessage());

        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
                "{\"status\":false,\"statusCode\":503,\"maintenance\":true,\"isTester\":false,\"title\":\""
                        + title + "\",\"message\":\"" + message + "\"}"
        );
    }

    private static String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }
}
