package pt.klx.learninghub.notification;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.notification.NotificationService.Notification;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.CurrentUser;

/** The caller's own notifications for the session role. */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public List<Notification> list() {
        CurrentUser u = CurrentUser.get();
        return notifications.list(u.employeeId(), u.role());
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread() {
        CurrentUser u = CurrentUser.get();
        return Map.of("unread", notifications.unread(u.employeeId(), u.role()));
    }

    @PostMapping("/{id}/read")
    public Map<String, Boolean> read(@PathVariable long id) {
        CurrentUser u = CurrentUser.get();
        if (!notifications.markRead(id, u.employeeId(), u.role())) {
            throw ApiException.forbidden();
        }
        return Map.of("read", true);
    }

    @PostMapping("/read-all")
    public Map<String, Integer> readAll() {
        CurrentUser u = CurrentUser.get();
        return Map.of("updated", notifications.markAllRead(u.employeeId(), u.role()));
    }
}
