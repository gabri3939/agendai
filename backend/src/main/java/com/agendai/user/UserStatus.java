package com.agendai.user;

public enum UserStatus {
    PENDING_VERIFICATION,
    ACTIVE,
    DISABLED,
    /** Conta excluída a pedido do titular: dados pessoais anonimizados. */
    DELETED
}
