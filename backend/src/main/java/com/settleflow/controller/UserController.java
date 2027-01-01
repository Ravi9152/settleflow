package com.settleflow.controller;

import com.settleflow.dto.ApiDtos.UserDto;
import com.settleflow.security.CurrentUser;
import com.settleflow.service.AuthService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@Tag(name = "Users")
public class UserController {
    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    public List<UserDto> listUsers() {
        return authService.listAllUsers();
    }

    @GetMapping("/me")
    public CurrentUser me(@AuthenticationPrincipal CurrentUser currentUser) {
        return currentUser;
    }
}
