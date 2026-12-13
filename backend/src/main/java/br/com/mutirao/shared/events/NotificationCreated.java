package br.com.mutirao.shared.events;

import java.util.UUID;

/** Nova notificação para `userId`; o tempo real avisa o navegador dela depois do commit. */
public record NotificationCreated(UUID userId) {}
