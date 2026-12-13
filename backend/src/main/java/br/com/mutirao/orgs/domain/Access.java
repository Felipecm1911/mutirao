package br.com.mutirao.orgs.domain;

/** Regra única de acesso a projetos: o papel efetivo vem do papel na organização e do papel no projeto. */
public final class Access {

    /** Em ordem crescente de poder. */
    public enum OrgRole {
        MEMBER, ADMIN, OWNER;

        public boolean atLeast(OrgRole other) {
            return compareTo(other) >= 0;
        }
    }

    /** Em ordem crescente de poder. */
    public enum ProjectRole {
        VIEWER, MEMBER, MANAGER;

        public boolean atLeast(ProjectRole other) {
            return compareTo(other) >= 0;
        }
    }

    private Access() {}

    /**
     * Papel efetivo no projeto, ou null sem acesso. Fora da organização ninguém entra (mesmo com uma linha antiga
     * em project_member); admin e dono da organização gerenciam todos os projetos dela.
     */
    public static ProjectRole effective(OrgRole orgRole, ProjectRole projectRole) {
        if (orgRole == null) {
            return null;
        }
        if (orgRole.atLeast(OrgRole.ADMIN)) {
            return ProjectRole.MANAGER;
        }
        return projectRole;
    }
}
