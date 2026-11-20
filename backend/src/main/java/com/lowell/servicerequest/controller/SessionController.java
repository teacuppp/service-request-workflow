package com.lowell.servicerequest.controller;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lowell.servicerequest.security.CurrentActorProvider;
import com.lowell.servicerequest.security.CurrentActorProvider.Role;
import com.lowell.servicerequest.service.DatabaseGuard;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile(DatabaseGuard.LOCAL_PROFILE)
public class SessionController {

    private final CurrentActorProvider currentActorProvider;

    private final boolean writerProfile;

    public SessionController(CurrentActorProvider currentActorProvider, Environment environment) {
        this.currentActorProvider = currentActorProvider;
        this.writerProfile = environment.matchesProfiles(D12WriterDatabaseGuard.PROFILE);
    }

    @GetMapping("/")
    public ResponseEntity<?> signedIn() {
        var shell = new ClassPathResource("ui/frontend/index.html");
        return shell.exists()
                ? ResponseEntity.ok().contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.noCache()).body(shell)
                : ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN)
                        .body("Signed in. Visit /logout to sign out.");
    }

    @GetMapping({"/tickets/new", "/tickets/new/", "/tickets/{id:[1-9][0-9]{0,18}}",
                 "/tickets/{id:[1-9][0-9]{0,18}}/"})
    public ResponseEntity<?> ticketPage() {
        var shell = new ClassPathResource("ui/frontend/index.html");
        if (!shell.exists()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.noCache()).body(shell);
    }

    @GetMapping(value = "/login", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> login(HttpServletRequest request, CsrfToken csrf) throws IOException {
        String notice = request.getParameterMap().containsKey("error")
                ? "<p class=\"notice error\" role=\"alert\">Sign-in failed. Check your username and password.</p>"
                : request.getParameterMap().containsKey("logout")
                        ? "<p class=\"notice\" role=\"status\">You signed out.</p>" : "";
        return formPage("ui/signin.html", csrf, notice);
    }

    @GetMapping(value = "/logout", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> logout(CsrfToken csrf) throws IOException {
        return formPage("ui/signout.html", csrf, "");
    }

    private static ResponseEntity<String> formPage(String template, CsrfToken csrf, String notice) throws IOException {
        String page = new ClassPathResource(template).getContentAsString(StandardCharsets.UTF_8)
                .replace("{{notice}}", notice)
                .replace("{{csrf_name}}", HtmlUtils.htmlEscape(csrf.getParameterName()))
                .replace("{{csrf_value}}", HtmlUtils.htmlEscape(csrf.getToken()));
        return ResponseEntity.ok().contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping(value = "/api/session", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SessionResponse> session(CsrfToken csrf) {
        var actor = currentActorProvider.requireCurrentActor();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SessionResponse(actor.userId(), actor.role(),
                        new CsrfResponse(csrf.getParameterName(), csrf.getHeaderName(), csrf.getToken()), writerProfile ? Boolean.TRUE : null));
    }

    public record SessionResponse(Long actorId, Role role, CsrfResponse csrf,
                                  @JsonInclude(JsonInclude.Include.NON_NULL) Boolean writerProfile) {
    }

    public record CsrfResponse(String parameterName, String headerName, String token) {
    }
}
