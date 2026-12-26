package com.commerce.inventory.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record OrderActionRequest(@NotNull UUID orderId) {}
