package tools.vitruv.framework.remote.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;
import static tools.vitruv.framework.remote.architecture.ModuleRulesTest.FORBIDDEN_IN_CORE_API;
import static tools.vitruv.framework.remote.architecture.ModuleRulesTest.exposeNoTypesFrom;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
import java.util.List;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.common.util.WrappedException;
import org.junit.jupiter.api.Test;

/** Checks the condition of the FR-003 rule on sample classes; core-api has no classes yet. */
class CoreApiSignatureRuleTest {

  static class Clean {
    public List<String> names(String prefix) throws IllegalStateException {
      return List.of(prefix);
    }
  }

  static class ReturnsEmfType {
    public URI uri() {
      return null;
    }
  }

  static class ThrowsEmfException {
    public void load() throws WrappedException {
      // Only the signature is checked.
    }
  }

  static class UsesEmfTypePrivately {
    public String name() {
      return String.valueOf(uri());
    }

    private URI uri() {
      return null;
    }
  }

  private static EvaluationResult evaluate(Class<?> sample) {
    return classes()
        .should(exposeNoTypesFrom(FORBIDDEN_IN_CORE_API))
        .evaluate(new ClassFileImporter().importClasses(sample));
  }

  @Test
  void passesPublicSignaturesWithAllowedTypes() {
    assertThat(evaluate(Clean.class).hasViolation()).isFalse();
    assertThat(evaluate(UsesEmfTypePrivately.class).hasViolation()).isFalse();
  }

  @Test
  void failsAForbiddenReturnType() {
    assertThat(evaluate(ReturnsEmfType.class).getFailureReport().getDetails())
        .singleElement()
        .asString()
        .contains("org.eclipse.emf.common.util");
  }

  @Test
  void failsAForbiddenExceptionType() {
    // Copilot review of PR #50: the throws clause is part of the public signature.
    assertThat(evaluate(ThrowsEmfException.class).getFailureReport().getDetails())
        .singleElement()
        .asString()
        .contains("org.eclipse.emf.common.util");
  }
}
