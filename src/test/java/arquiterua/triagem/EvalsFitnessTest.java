package arquiterua.triagem;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class EvalsFitnessTest {
    @Test
    void evals_pass_with_fake_model() {
        assertDoesNotThrow(() -> TriagemService.runEvals("fake"));
    }
}