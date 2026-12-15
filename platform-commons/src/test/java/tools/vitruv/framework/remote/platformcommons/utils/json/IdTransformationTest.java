package tools.vitruv.framework.remote.platformcommons.utils.json;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.eclipse.emf.common.util.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IdTransformationTest {

  @TempDir Path storage;

  @Test
  void toGlobal_relativeKnownModel_resolvesUnderStorage() {
    IdTransformation transformation = new IdTransformation(storage);

    URI global = transformation.toGlobal(URI.createURI("/example.model2"));

    assertThat(global.isFile()).isTrue();
    assertThat(global.toString()).doesNotContain("file%3A");
    assertThat(global.toFileString().replace('\\', '/'))
        .isEqualTo(
            storage
                .resolve("example.model2")
                .toAbsolutePath()
                .normalize()
                .toString()
                .replace('\\', '/'));
  }

  @Test
  void toGlobal_absoluteFileUriForKnownModel_doesNotDoubleWrapFileScheme() {
    IdTransformation transformation = new IdTransformation(storage);
    URI misplaced =
        URI.createFileURI(
            storage
                .getRoot()
                .resolve("VitruviusServer")
                .resolve("example.model2")
                .toString()
                .replace('\\', '/'));

    URI global = transformation.toGlobal(misplaced);

    assertThat(global.isFile()).isTrue();
    assertThat(global.toString()).doesNotContain("file%3A");
    assertThat(global.toString()).startsWith("file:");
    // Must not nest file: inside a filesystem path under the server cwd
    assertThat(global.toFileString()).doesNotContain("file:");
    assertThat(global.toFileString().replace('\\', '/'))
        .isEqualTo(
            storage
                .resolve("example.model2")
                .toAbsolutePath()
                .normalize()
                .toString()
                .replace('\\', '/'));
  }

  @Test
  void isWithinVsum_acceptsVsumRelativeAndKnownModelUris() {
    IdTransformation transformation = new IdTransformation(storage);
    URI misplacedKnownModel =
        URI.createFileURI(
            storage
                .getRoot()
                .resolve("elsewhere")
                .resolve("example.model")
                .toString()
                .replace('\\', '/'));

    assertThat(transformation.isWithinVsum(URI.createURI("/example.model"))).isTrue();
    assertThat(transformation.isWithinVsum(URI.createURI("/sub/other.model"))).isTrue();
    assertThat(transformation.isWithinVsum(URI.createURI(JsonFieldName.TEMP_VALUE))).isTrue();
    assertThat(transformation.isWithinVsum(misplacedKnownModel)).isTrue();
  }

  @Test
  void isWithinVsum_rejectsUrisEscapingTheVsumFolder() {
    IdTransformation transformation = new IdTransformation(storage);
    URI outside =
        URI.createFileURI(
            storage
                .getRoot()
                .resolve("outside")
                .resolve("evil.jar")
                .toString()
                .replace('\\', '/'));

    assertThat(transformation.isWithinVsum(URI.createURI("../evil.model"))).isFalse();
    assertThat(transformation.isWithinVsum(URI.createURI("/a/../../evil.model"))).isFalse();
    assertThat(transformation.isWithinVsum(URI.createURI("..\\evil.model"))).isFalse();
    assertThat(transformation.isWithinVsum(outside)).isFalse();
    assertThat(transformation.isWithinVsum(URI.createURI("http://example.org/evil.model")))
        .isFalse();
    assertThat(transformation.isWithinVsum(null)).isFalse();
  }

  @Test
  void toLocal_and_toGlobal_roundTrip() {
    IdTransformation transformation = new IdTransformation(storage);
    URI original =
        URI.createFileURI(storage.resolve("example.model").toString().replace('\\', '/'));

    URI local = transformation.toLocal(original);
    URI global = transformation.toGlobal(local);

    assertThat(local.toString()).isEqualTo("/example.model");
    assertThat(global.toFileString().replace('\\', '/'))
        .isEqualTo(original.toFileString().replace('\\', '/'));
  }

  @Test
  void toLocal_siblingFolderWithTheSamePrefix_staysGlobal() {
    // Copilot review of PR #52: a text prefix check counted .../vsum10 as inside .../vsum1.
    IdTransformation transformation = new IdTransformation(storage.resolve("vsum1"));
    URI sibling =
        URI.createFileURI(
            storage.resolve("vsum10").resolve("m.model").toString().replace('\\', '/'));

    assertThat(transformation.toLocal(sibling)).isEqualTo(sibling);
  }

  @Test
  void toGlobal_knownModelNameWithAnotherScheme_isNotMappedOrAccepted() {
    // Copilot review of PR #52; joint spec 002 FR-026: resource URIs stay in the VSUM folder.
    IdTransformation transformation = new IdTransformation(storage);
    URI foreign = URI.createURI("http://example.org/example.model");

    assertThat(transformation.toGlobal(foreign)).isEqualTo(foreign);
    assertThat(transformation.isWithinVsum(foreign)).isFalse();
  }
}
