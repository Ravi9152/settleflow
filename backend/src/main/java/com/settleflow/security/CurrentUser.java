package com.settleflow.security;

import java.util.UUID;

public record CurrentUser(UUID id, String email, String name) {}
