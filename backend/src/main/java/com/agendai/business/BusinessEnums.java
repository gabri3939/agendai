package com.agendai.business;

/** Enumerações do domínio de negócios (espelham os CHECKs do banco). */
public final class BusinessEnums {

    private BusinessEnums() {}

    public enum Category { BARBERSHOP, BEAUTY_SALON, CLINIC, AESTHETICS, WELLNESS, FREELANCER, OTHER }

    public enum Status { ACTIVE, PAUSED, CLOSED }

    /** Papel de um usuário DENTRO de um negócio. */
    public enum MemberRole { ADMIN, PROFESSIONAL }
}
