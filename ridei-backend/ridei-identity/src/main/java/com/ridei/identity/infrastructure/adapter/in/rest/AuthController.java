package com.ridei.identity.infrastructure.adapter.in.rest;

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import com.ridei.identity.application.GoogleAuthResult;
import com.ridei.identity.application.IssueServiceTokenCommand;
import com.ridei.identity.application.ServiceToken;
import com.ridei.identity.application.LoginCommand;
import com.ridei.identity.application.LoginResult;
import com.ridei.identity.application.LoginWithGoogleCommand;
import com.ridei.identity.application.RefreshTokenCommand;
import com.ridei.identity.application.RefreshTokenResult;
import com.ridei.identity.application.RequestTemporaryPasswordCommand;
import com.ridei.identity.application.ResendVerificationEmailCommand;
import com.ridei.identity.application.ResetPasswordCommand;
import com.ridei.identity.application.VerifyEmailCommand;
import com.ridei.identity.domain.exception.InvalidOrExpiredVerificationTokenException;
import com.ridei.identity.domain.model.Email;
import com.ridei.identity.application.port.in.IssueServiceTokenUseCase;
import com.ridei.identity.application.port.in.LoginUseCase;
import com.ridei.identity.application.port.in.LoginWithGoogleUseCase;
import com.ridei.identity.application.port.in.RefreshTokenUseCase;
import com.ridei.identity.application.port.in.RequestTemporaryPasswordUseCase;
import com.ridei.identity.application.port.in.ResendVerificationEmailUseCase;
import com.ridei.identity.application.port.in.ResetPasswordUseCase;
import com.ridei.identity.application.port.in.ValidateTokenUseCase;
import com.ridei.identity.application.port.in.VerifyEmailUseCase;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    
    private final LoginWithGoogleUseCase loginWithGoogleUseCase;
    private final ValidateTokenUseCase validateTokenUseCase;
    private final LoginUseCase loginUseCase;
    private final RequestTemporaryPasswordUseCase requestTemporaryPasswordUseCase;
    private final ResetPasswordUseCase resetPasswordUseCase;
    private final VerifyEmailUseCase verifyEmailUseCase;
    private final ResendVerificationEmailUseCase resendVerificationEmailUseCase;
    private final ITemplateEngine templateEngine;
    private final RefreshTokenUseCase refreshTokenUseCase;
    private final IssueServiceTokenUseCase issueServiceTokenUseCase;

    public AuthController(
        LoginWithGoogleUseCase loginWithGoogleUseCase,
        ValidateTokenUseCase validateTokenUseCase,
        LoginUseCase loginUseCase,
        RequestTemporaryPasswordUseCase requestTemporaryPasswordUseCase,
        ResetPasswordUseCase resetPasswordUseCase,
        VerifyEmailUseCase verifyEmailUseCase,
        ResendVerificationEmailUseCase resendVerificationEmailUseCase,
        ITemplateEngine templateEngine,
        RefreshTokenUseCase refreshTokenUseCase,
        IssueServiceTokenUseCase issueServiceTokenUseCase
    ) {

        this.loginWithGoogleUseCase = loginWithGoogleUseCase;
        this.validateTokenUseCase = validateTokenUseCase;
        this.loginUseCase = loginUseCase;
        this.requestTemporaryPasswordUseCase = requestTemporaryPasswordUseCase;
        this.resetPasswordUseCase = resetPasswordUseCase;
        this.verifyEmailUseCase = verifyEmailUseCase;
        this.resendVerificationEmailUseCase = resendVerificationEmailUseCase;
        this.templateEngine = templateEngine;
        this.refreshTokenUseCase = refreshTokenUseCase;
        this.issueServiceTokenUseCase = issueServiceTokenUseCase;
    }

    /** Token de servei (C§1.5): el demana ridei-sessions amb una asserció de client signada (D1). */
    @PostMapping("/service-token")
    public ResponseEntity<ServiceTokenResponseDTO> serviceToken(@RequestBody ServiceTokenRequestDTO dto) {
        ServiceToken token = issueServiceTokenUseCase.issue(
            new IssueServiceTokenCommand(dto == null ? null : dto.clientAssertion()));
        return ResponseEntity.ok(new ServiceTokenResponseDTO(token.accessToken(), token.expiresIn()));
    }

    @PostMapping("/google")
    public ResponseEntity<GoogleAuthResponseDTO> loginWithGoogle(
        @RequestBody @Valid GoogleAuthRequestDTO dto
    ) {
        GoogleAuthResult result = loginWithGoogleUseCase.login(new LoginWithGoogleCommand(dto.getIdToken()));
        return ResponseEntity.ok(new GoogleAuthResponseDTO(
            result.accessToken(),
            result.refreshToken(),
            result.email(),
            result.needsOnboarding()
        ));
    }

    @GetMapping("/validate")
    public ResponseEntity<Void> validate(@RequestHeader("Authorization") String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String token = authHeader.substring(7);
        boolean valid = validateTokenUseCase.validate(token);

        return valid
            ? ResponseEntity.ok().build()
            : ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(
        @RequestBody @Valid LoginRequestDTO dto
    ) {
        LoginResult result = loginUseCase.login(
            new LoginCommand(
                new Email(dto.getEmail()),
                dto.getPassword()
            )
        );

        return ResponseEntity.ok(new LoginResponseDTO(
            result.userId().value().toString(),
            result.email(),
            result.accessToken(),
            result.refreshToken(),
            result.needsOnboarding()
        ));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(
        @RequestBody @Valid ForgotPasswordRequestDTO dto,
        Locale locale
    ) {
        requestTemporaryPasswordUseCase.request(new RequestTemporaryPasswordCommand(dto.getEmail(), locale));
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(
        @RequestBody @Valid ResetPasswordRequestDTO dto,
        Locale locale
    ) {
        resetPasswordUseCase.reset(new ResetPasswordCommand(
            new Email(dto.getEmail()), 
            dto.getTemporaryPassword(),
            dto.getNewPassword(),
            locale
        ));
        return ResponseEntity.noContent().build();
    }

    // GET solo comprueba el token, sin efectos secundarios — así un escáner de seguridad de
    // correo (Safe Links, antivirus corporativos) puede visitarlo sin invalidarlo antes de tiempo.
    @GetMapping(value = "/verify-email", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> showVerifyEmailConfirmation(
        @RequestParam String token,
        @RequestParam(required = false) String lang
    ) {
        Locale locale = resolveLocale(lang);

        if (!verifyEmailUseCase.isTokenValid(token)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(templateEngine.process("verification/error", new Context()));
        }
        Context context = new Context(locale);
        context.setVariable("token", token);
        context.setVariable("lang", lang);
        return ResponseEntity.ok(templateEngine.process("verification/confirm", context));
    }

    @PostMapping(value = "/verify-email", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirmVerifyEmail(
        @RequestParam String token,
        @RequestParam (required = false) String lang
    ) {
        Locale locale = resolveLocale(lang);

        try {
            verifyEmailUseCase.verify(new VerifyEmailCommand(token));
            return ResponseEntity.ok(templateEngine.process("verification/success", new Context(locale)));
        } catch (InvalidOrExpiredVerificationTokenException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(templateEngine.process("verification/error", new Context()));
        }
    }

    @PostMapping("/resend-verification-email")
    public ResponseEntity<Void> resendVerificationEmail(
        @RequestBody @Valid ResendVerificationEmailRequestDTO dto,
        Locale locale
    ) {
        resendVerificationEmailUseCase.resend(new ResendVerificationEmailCommand(new Email(dto.getEmail()), locale));
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/refresh")
    public ResponseEntity<RefreshTokenResponseDTO> refresh(@RequestBody @Valid RefreshTokenRequestDTO dto) {
        RefreshTokenResult result = refreshTokenUseCase.refresh(new RefreshTokenCommand(dto.getRefreshToken()));
        return ResponseEntity.ok(new RefreshTokenResponseDTO(result.accessToken()));
    }

    private Locale resolveLocale(String lang) {
        return (lang == null || lang.isBlank()) ? Locale.ENGLISH : Locale.of(lang);
    }
}
