package br.com.mutirao.collab.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.com.mutirao.collab.domain.Mentions.Person;

class MentionsTest {

    private final UUID ana = UUID.randomUUID();
    private final UUID anaPaula = UUID.randomUUID();
    private final UUID bruno = UUID.randomUUID();
    private final List<Person> people = List.of(new Person(ana, "Ana"), new Person(anaPaula, "Ana Paula Souza"),
            new Person(bruno, "Bruno Lima"));

    @Test
    void achaPeloNomeCompletoSemDiferenciarMaiusculas() {
        assertThat(Mentions.find("oi @bruno lima, pode ver?", people)).containsExactly(bruno);
    }

    @Test
    void nomeMaisLongoGanhaDoPrefixo() {
        assertThat(Mentions.find("@Ana Paula Souza revisa", people)).containsExactly(anaPaula);
        assertThat(Mentions.find("@Ana revisa", people)).containsExactly(ana);
    }

    @Test
    void variasMencoesSemRepetir() {
        assertThat(Mentions.find("@Ana e @Bruno Lima e @ana de novo", people)).containsExactlyInAnyOrder(ana, bruno);
    }

    @Test
    void precisaTerminarNoFimDaPalavra() {
        assertThat(Mentions.find("@Anabela não é ninguém", people)).isEmpty();
        assertThat(Mentions.find("@Ana.", people)).containsExactly(ana);
    }

    @Test
    void arrobaNoMeioDeEmailNaoEhMencao() {
        assertThat(Mentions.find("mande para contato@Ana", people)).isEmpty();
        assertThat(Mentions.find("sem menção", people)).isEmpty();
        assertThat(Mentions.find("@", people)).isEmpty();
    }

    @Test
    void homonimosFicamComOPrimeiroDaLista() {
        UUID outraAna = UUID.randomUUID();
        assertThat(Mentions.find("@Ana", List.of(new Person(ana, "Ana"), new Person(outraAna, "ana")))).containsExactly(ana);
    }

    @Test
    void acentosContam() {
        UUID joao = UUID.randomUUID();
        assertThat(Mentions.find("@João!", List.of(new Person(joao, "João")))).containsExactly(joao);
    }
}
