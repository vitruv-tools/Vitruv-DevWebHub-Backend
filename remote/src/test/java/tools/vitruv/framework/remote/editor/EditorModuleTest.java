package tools.vitruv.framework.remote.editor;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.vitruv.framework.remote.coreapi.commands.TaskCommands;
import tools.vitruv.framework.remote.coreapi.commands.ViewCommands;
import tools.vitruv.framework.remote.coreapi.commands.VsumCommands;
import tools.vitruv.framework.remote.coreapi.queries.MetamodelQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;
import tools.vitruv.framework.remote.hubapi.InconsistencyItems;

/**
 * The Editor runs alone (spec 006 T087): Spring Modulith starts only the module {@code editor},
 * and the ports of the core and of the Hub are mocks. Its own in-memory database keeps the shared
 * one of the {@code @IntegrationTest} suites untouched.
 */
@ApplicationModuleTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(
    properties = "spring.datasource.url=jdbc:h2:mem:editor-module-test;MODE=PostgreSQL")
class EditorModuleTest {

  @MockitoBean private VsumCommands vsumCommands;
  @MockitoBean private ViewCommands viewCommands;
  @MockitoBean private TaskCommands taskCommands;
  @MockitoBean private MetamodelQueries metamodelQueries;
  @MockitoBean private InconsistencyItems inconsistencyItems;

  @Autowired private MockMvc mvc;

  @Test
  void listsTheVsumsOfTheCore() throws Exception {
    UUID id = UUID.randomUUID();
    when(vsumCommands.list())
        .thenReturn(List.of(new VsumSummary(id, "First Vsum", "...", "SystemRootVsum")));

    mvc.perform(get("/v1/vsums"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].id", is(id.toString())))
        .andExpect(jsonPath("$[0].name", is("First Vsum")))
        .andExpect(jsonPath("$[0].description", is("...")))
        .andExpect(jsonPath("$[0].metamodelName", is("SystemRootVsum")));
  }
}
