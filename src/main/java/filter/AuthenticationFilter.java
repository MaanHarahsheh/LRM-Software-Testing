package filter;

import java.io.IOException;
import java.sql.SQLException;
import model.User;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public final class AuthenticationFilter implements Filter {
    @Override
    public void doFilter(ServletRequest input, ServletResponse output, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) input;
        HttpServletResponse response = (HttpServletResponse) output;
        response.setHeader("Cache-Control", "no-store");

        // Keep the servlet test and both entry forms accessible before login.
        String path = request.getPathInfo();
        if ("/user".equals(request.getServletPath()) && (path == null || "/".equals(path)
                || "/login".equals(path) || "/register".equals(path))) {
            chain.doFilter(request, response);
            return;
        }

        var session = request.getSession(false);
        if (session == null || !(session.getAttribute(SessionKeys.USER_ID) instanceof Long id)
                || !(session.getAttribute(SessionKeys.ROLE) instanceof String role)
                || !(session.getAttribute(SessionKeys.SESSION_VERSION) instanceof Long version)) {
            if (session != null && session.getAttribute(SessionKeys.USER_ID) != null) {
                session.invalidate();
            }
            response.sendRedirect(request.getContextPath() + "/user/login");
            return;
        }
        User.Account account = new User.Account(id, role, version);
        try {
            if (!User.isCurrent(account)) {
                session.invalidate();
                response.sendRedirect(request.getContextPath() + "/user/login");
                return;
            }
        } catch (SQLException ex) {
            request.getServletContext().log("Could not check account status", ex);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        request.setAttribute("account", account);
        chain.doFilter(request, response);
    }
}
