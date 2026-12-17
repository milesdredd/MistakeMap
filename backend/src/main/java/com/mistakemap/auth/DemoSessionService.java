package com.mistakemap.auth;

import com.mistakemap.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class DemoSessionService {

    static final String USER_ID_ATTRIBUTE = "mistakemap.demoUserId";

    private final AppUserRepository userRepository;

    public DemoSessionService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public AppUser login(HttpServletRequest request, String username) {
        String normalizedUsername = username.trim();
        AppUser user = userRepository.findByUsername(normalizedUsername)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Unknown demo account"
                ));

        HttpSession session = request.getSession(true);
        request.changeSessionId();
        session.setAttribute(USER_ID_ATTRIBUTE, user.getId());
        return user;
    }

    public AppUser currentUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Demo login required");
        }

        Object value = session.getAttribute(USER_ID_ATTRIBUTE);
        if (!(value instanceof Number userId)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Demo login required");
        }

        return userRepository.findById(userId.longValue())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Demo login required"
                ));
    }

    public AppUser currentStudent(HttpServletRequest request) {
        AppUser user = currentUser(request);
        if (user.getRole() != UserRole.STUDENT) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Student access required"
            );
        }
        return user;
    }

    public AppUser currentTeacher(HttpServletRequest request) {
        AppUser user = currentUser(request);
        if (user.getRole() != UserRole.TEACHER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Teacher access required"
            );
        }
        return user;
    }

    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
