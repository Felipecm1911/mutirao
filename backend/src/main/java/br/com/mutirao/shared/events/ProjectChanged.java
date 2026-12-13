package br.com.mutirao.shared.events;

import java.util.UUID;

/**
 * Algo mudou num projeto. Publicado dentro da transação; o tempo real só repassa depois do commit.
 * O cliente não confia no conteúdo: só recarrega o que mudou pela API (que confere as permissões).
 */
public record ProjectChanged(UUID projectId, String kind, UUID taskId, UUID actorId) {

    public static final String PROJECT = "project";
    public static final String TASK = "task";
    public static final String COMMENT = "comment";
}
