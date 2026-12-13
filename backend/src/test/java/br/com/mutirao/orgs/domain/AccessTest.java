package br.com.mutirao.orgs.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import br.com.mutirao.orgs.domain.Access.OrgRole;
import br.com.mutirao.orgs.domain.Access.ProjectRole;

class AccessTest {

    @Test
    void quemNaoEhDaOrganizacaoNaoVeNada() {
        assertThat(Access.effective(null, ProjectRole.MANAGER)).isNull();
        assertThat(Access.effective(null, null)).isNull();
    }

    @Test
    void adminEDonoDaOrganizacaoGerenciamTodosOsProjetos() {
        assertThat(Access.effective(OrgRole.OWNER, null)).isEqualTo(ProjectRole.MANAGER);
        assertThat(Access.effective(OrgRole.ADMIN, ProjectRole.VIEWER)).isEqualTo(ProjectRole.MANAGER);
    }

    @Test
    void membroDaOrganizacaoSoVeProjetosEmQueFoiIncluido() {
        assertThat(Access.effective(OrgRole.MEMBER, null)).isNull();
        assertThat(Access.effective(OrgRole.MEMBER, ProjectRole.VIEWER)).isEqualTo(ProjectRole.VIEWER);
        assertThat(Access.effective(OrgRole.MEMBER, ProjectRole.MEMBER)).isEqualTo(ProjectRole.MEMBER);
    }

    @Test
    void papeisTemOrdem() {
        assertThat(ProjectRole.MANAGER.atLeast(ProjectRole.MEMBER)).isTrue();
        assertThat(ProjectRole.MEMBER.atLeast(ProjectRole.MEMBER)).isTrue();
        assertThat(ProjectRole.VIEWER.atLeast(ProjectRole.MEMBER)).isFalse();
        assertThat(OrgRole.OWNER.atLeast(OrgRole.ADMIN)).isTrue();
        assertThat(OrgRole.MEMBER.atLeast(OrgRole.ADMIN)).isFalse();
    }
}
