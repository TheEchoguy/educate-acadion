package com.acadion.backend.controller;

import com.acadion.backend.dto.LoginRequest;
import com.acadion.backend.dto.RegisterRequest;
import com.acadion.backend.dto.ResendOtpRequest;
import com.acadion.backend.dto.ResendOtpResponse;
import com.acadion.backend.dto.VerifyOtpRequest;
import com.acadion.backend.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    // REGISTER API
    @PostMapping("/register")
    public ResponseEntity<?> register(
            @Valid @RequestBody RegisterRequest request
    ) {

        try {
            String result = authService.register(request);
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // LOGIN API
    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request
    ) {

        try {
            String token = authService.login(request);
            return ResponseEntity.ok(token);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // VERIFY OTP API
    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request
    ) {

        try {
            String result = authService.verifyOtp(
                    request.getEmail(),
                    request.getOtp()
            );
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // RESEND OTP API
    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(
            @Valid @RequestBody ResendOtpRequest request
    ) {
        try {
            ResendOtpResponse response = authService.resendOtp(request);
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // TEST EMAIL API
    @GetMapping("/test-email")
    public ResponseEntity<?> testEmail(@RequestParam String to) {
        String result = authService.testEmail(to);
        return ResponseEntity.ok(Map.of("result", result));
    }
}