package tools.vitruv.framework.remote;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.identityapi.KnowledgeCatalog;
import tools.vitruv.framework.remote.identityapi.UserDirectory;
import tools.vitruv.framework.remote.modules.users.controller.UserProfileController;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUserRepo;
import tools.vitruv.framework.remote.modules.users.model.entities.UserMetamodelRepo;
import tools.vitruv.framework.remote.modules.users.model.services.KnowledgeMetamodelCatalog;
import tools.vitruv.framework.remote.modules.users.model.services.UserDirectoryImpl;
import tools.vitruv.framework.remote.modules.users.usecases.UserProfileUseCases;

@IntegrationTest
class VitruviusServerApplicationTests {

  @Autowired private ApplicationContext context;

  @Test
  void contextLoads() {}

  @Test
  void contextHoldsEveryIdentityBean() {
    assertThat(context.getBean(UserDirectory.class)).isInstanceOf(UserDirectoryImpl.class);
    assertThat(context.getBean(KnowledgeCatalog.class))
        .isInstanceOf(KnowledgeMetamodelCatalog.class);
    assertThat(context.getBeanNamesForType(UserProfileController.class)).hasSize(1);
    assertThat(context.getBeanNamesForType(UserProfileUseCases.class)).hasSize(1);
    assertThat(context.getBeanNamesForType(AppUserRepo.class)).hasSize(1);
    assertThat(context.getBeanNamesForType(UserMetamodelRepo.class)).hasSize(1);
  }
}
