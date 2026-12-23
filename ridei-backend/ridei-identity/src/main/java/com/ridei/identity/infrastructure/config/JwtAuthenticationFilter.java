package com.ridei.identity.infrastructure.config;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.ridei.identity.domain.model.UserId;
import com.ridei.identity.domain.port.out.JwtPort;
import com.ridei.identity.domain.port.out.UserRepositoryPort;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;

@AllArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtPort jwt;
    private final UserRepositoryPort userRepository;

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);

            // Els tokens de servei (rol SERVICE, C§1.5) no són d'un usuari: identity no els accepta
            // a cap ruta, i la petició queda sense autenticar (401), mai un UserId.of que peti en 500.
            if (jwt.validateAccessToken(token) && !"SERVICE".equals(jwt.extractRole(token))) {
                UserId userId = jwt.extractUserId(token);
                int tokenVersion = jwt.extractTokenVersion(token);

                userRepository.findById(userId)
                    .filter(user -> user.getTokenVersion() == tokenVersion)
                    .ifPresent(user -> {
                        String role = jwt.extractRole(token);
                        UsernamePasswordAuthenticationToken authenticationToken =
                            new UsernamePasswordAuthenticationToken(
                                userId.value().toString(),
                                null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + role))
                            );
                        SecurityContextHolder.getContext().setAuthentication(authenticationToken);
                    });
            }
        }

        filterChain.doFilter(request, response);
    }
    
}
