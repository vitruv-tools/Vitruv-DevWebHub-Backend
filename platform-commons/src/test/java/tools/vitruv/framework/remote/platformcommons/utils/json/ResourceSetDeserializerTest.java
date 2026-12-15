package tools.vitruv.framework.remote.platformcommons.utils.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.JsonProcessingException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResourceSetDeserializerTest {

  private static final String CONTENT =
      "{\"eClass\":\"http://www.eclipse.org/emf/2002/Ecore#//EPackage\",\"name\":\"p\"}";

  @TempDir Path storage;

  @BeforeAll
  static void registerEcore() {
    EPackage.Registry.INSTANCE.put(EcorePackage.eNS_URI, EcorePackage.eINSTANCE);
  }

  private static String resourceSet(String uri) {
    return "[{\"uri\":\"" + uri + "\",\"content\":" + CONTENT + "}]";
  }

  @Test
  void deserialize_keepsResourcesInMemoryWithoutWritingFiles() throws Exception {
    Path vsum = Files.createDirectories(storage.resolve("vsum"));
    JsonMapper mapper = new JsonMapper(vsum);

    ResourceSet resourceSet = mapper.deserialize(resourceSet("/example.model"), ResourceSet.class);

    assertThat(resourceSet.getResources()).hasSize(1);
    assertThat(resourceSet.getResources().get(0).getContents()).hasSize(1);
    assertThat(vsum.resolve("example.model")).doesNotExist();
  }

  @Test
  void deserialize_rejectsRelativePathEscapingTheVsumFolder() throws Exception {
    Path vsum = Files.createDirectories(storage.resolve("vsum"));
    JsonMapper mapper = new JsonMapper(vsum);

    assertThatThrownBy(() -> mapper.deserialize(resourceSet("../evil.model"), ResourceSet.class))
        .isInstanceOf(JsonProcessingException.class)
        .hasMessageContaining("Invalid resource URI");
    assertThat(storage.resolve("evil.model")).doesNotExist();
  }

  @Test
  void deserialize_rejectsAbsoluteFileUriOutsideTheVsumFolder() throws Exception {
    Path vsum = Files.createDirectories(storage.resolve("vsum"));
    JsonMapper mapper = new JsonMapper(vsum);
    String outside = storage.resolve("outside.model").toUri().toString();

    assertThatThrownBy(() -> mapper.deserialize(resourceSet(outside), ResourceSet.class))
        .isInstanceOf(JsonProcessingException.class)
        .hasMessageContaining("Invalid resource URI");
    assertThat(storage.resolve("outside.model")).doesNotExist();
  }
}
