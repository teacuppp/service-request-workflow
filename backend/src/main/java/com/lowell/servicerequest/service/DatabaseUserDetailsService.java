package com.lowell.servicerequest.service;

import com.lowell.servicerequest.entity.ApplicationUser;
import com.lowell.servicerequest.repository.UserRepository;
import com.lowell.servicerequest.security.ApplicationPrincipal;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_ADMINISTRATOR;
import static com.lowell.servicerequest.security.ApplicationPrincipal.ROLE_REQUESTER;

@Service
@Profile(DatabaseGuard.LOCAL_PROFILE)
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserRepository users;
    private final DatabaseGuard databaseGuard;

    public DatabaseUserDetailsService(UserRepository users, DatabaseGuard databaseGuard) {
        this.users = users;
        this.databaseGuard = databaseGuard;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        try {
            databaseGuard.requireIsolatedDatabase();
        } catch (DatabaseGuard.Rejected rejected) {
            throw new AuthenticationServiceException("The isolated authentication database could not be verified.");
        }

        ApplicationUser user = users.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Account is unavailable."));
        if (!user.getPasswordHash().startsWith("{bcrypt}")) {
            throw new UsernameNotFoundException("Account is unavailable.");
        }

        String role = switch (user.getRole()) {
            case "Requester" -> ROLE_REQUESTER;
            case "Administrator" -> ROLE_ADMINISTRATOR;
            case null, default -> throw new UsernameNotFoundException("Account is unavailable.");
        };
        return new ApplicationPrincipal(user.getId(), user.getUsername(), user.getPasswordHash(),
                List.of(new SimpleGrantedAuthority(role)));
    }
}
