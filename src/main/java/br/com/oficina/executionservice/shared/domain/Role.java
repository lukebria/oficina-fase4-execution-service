package br.com.oficina.executionservice.shared.domain;

/** Perfis do JWT emitido pelo OS Service. O atendente não tem rota aqui, mas o perfil existe no token. */
public enum Role {
    ADMIN,
    ATTENDANT,
    MECHANIC
}
