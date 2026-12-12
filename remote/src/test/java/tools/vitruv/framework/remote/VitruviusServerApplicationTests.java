package tools.vitruv.framework.remote;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import tools.vitruv.framework.remote.config.PropagationExecutorConfig;
import tools.vitruv.framework.remote.config.PropagationProperties;
import tools.vitruv.framework.remote.config.VsumProperties;
import tools.vitruv.framework.remote.coreapi.commands.TaskCommands;
import tools.vitruv.framework.remote.coreapi.commands.ViewCommands;
import tools.vitruv.framework.remote.coreapi.commands.VsumCommands;
import tools.vitruv.framework.remote.coreapi.queries.MetamodelQueries;
import tools.vitruv.framework.remote.coreapi.queries.ModelGraphQueries;
import tools.vitruv.framework.remote.coreapi.queries.SnapshotQueries;
import tools.vitruv.framework.remote.coreapi.queries.TaskQueries;
import tools.vitruv.framework.remote.coreapi.queries.ViewQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumQueries;
import tools.vitruv.framework.remote.helper.IntegrationTest;
import tools.vitruv.framework.remote.identityapi.KnowledgeCatalog;
import tools.vitruv.framework.remote.identityapi.UserDirectory;
import tools.vitruv.framework.remote.modules.users.controller.UserProfileController;
import tools.vitruv.framework.remote.modules.users.model.entities.AppUserRepo;
import tools.vitruv.framework.remote.modules.users.model.entities.UserMetamodelRepo;
import tools.vitruv.framework.remote.modules.users.model.services.KnowledgeMetamodelCatalog;
import tools.vitruv.framework.remote.modules.users.model.services.UserDirectoryImpl;
import tools.vitruv.framework.remote.modules.users.usecases.UserProfileUseCases;
import tools.vitruv.framework.remote.modules.vsums.async.AsyncPropagationService;
import tools.vitruv.framework.remote.modules.vsums.async.PerVsumSerialOrdering;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationOrdering;
import tools.vitruv.framework.remote.modules.vsums.async.PropagationTaskRegistry;
import tools.vitruv.framework.remote.modules.vsums.async.ServerInteractionResultProvider;
import tools.vitruv.framework.remote.modules.vsums.async.VitruviusInteractionResultProvider;
import tools.vitruv.framework.remote.modules.vsums.model.entities.ViewUpdateRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.VsumInfoRepo;
import tools.vitruv.framework.remote.modules.vsums.model.manager.SelectorManager;
import tools.vitruv.framework.remote.modules.vsums.model.manager.ViewManager;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumManager;
import tools.vitruv.framework.remote.modules.vsums.model.manager.VsumProviderManager;
import tools.vitruv.framework.remote.modules.vsums.model.services.EcoreModelLoader;
import tools.vitruv.framework.remote.modules.vsums.model.services.ViewService;
import tools.vitruv.framework.remote.modules.vsums.model.services.VsumProviderLoader;
import tools.vitruv.framework.remote.modules.vsums.queries.CoreQueriesImpl;
import tools.vitruv.framework.remote.modules.vsums.queries.MetamodelQueriesImpl;
import tools.vitruv.framework.remote.modules.vsums.queries.ModelGraphQueriesImpl;
import tools.vitruv.framework.remote.modules.vsums.usecases.PropagationTaskUseCases;
import tools.vitruv.framework.remote.modules.vsums.usecases.ViewUseCases;
import tools.vitruv.framework.remote.modules.vsums.usecases.VsumInfoUseCases;
import tools.vitruv.framework.remote.modules.vsums.usecases.VsumUseCases;
import tools.vitruv.framework.remote.modules.vsums.usecases.strategies.ViewUseCasesStrategy;
import tools.vitruv.framework.remote.modules.vsums.usecases.strategies.VsumUseCasesStrategy;
import tools.vitruv.framework.remote.modules.vsums.usecasesimpls.InternalViewStrategyImpl;
import tools.vitruv.framework.remote.modules.vsums.usecasesimpls.InternalVsumStrategyImpl;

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

  @Test
  void contextHoldsEveryCoreBean() {
    assertThat(context.getBean(PropagationOrdering.class))
        .isInstanceOf(PerVsumSerialOrdering.class);
    assertThat(context.getBean(TaskCommands.class)).isInstanceOf(PropagationTaskUseCases.class);
    assertThat(context.getBean(ViewCommands.class)).isInstanceOf(ViewUseCases.class);
    assertThat(context.getBean(VsumCommands.class)).isInstanceOf(VsumUseCases.class);
    assertThat(context.getBean(MetamodelQueries.class)).isInstanceOf(MetamodelQueriesImpl.class);
    assertThat(context.getBean(ModelGraphQueries.class))
        .isInstanceOf(ModelGraphQueriesImpl.class);
    for (Class<?> port :
        List.of(TaskQueries.class, ViewQueries.class, SnapshotQueries.class, VsumQueries.class)) {
      assertThat(context.getBean(port)).isInstanceOf(CoreQueriesImpl.class);
    }
    assertThat(context.getBean(ViewUseCasesStrategy.class))
        .isInstanceOf(InternalViewStrategyImpl.class);
    assertThat(context.getBean(VsumUseCasesStrategy.class))
        .isInstanceOf(InternalVsumStrategyImpl.class);
    assertThat(context.getBean("propagationExecutor")).isInstanceOf(Executor.class);
    for (Class<?> type :
        List.of(
            AsyncPropagationService.class,
            PropagationTaskRegistry.class,
            ServerInteractionResultProvider.class,
            VitruviusInteractionResultProvider.class,
            SelectorManager.class,
            ViewManager.class,
            VsumManager.class,
            VsumProviderManager.class,
            EcoreModelLoader.class,
            ViewService.class,
            VsumProviderLoader.class,
            VsumInfoUseCases.class,
            ViewUpdateRepo.class,
            VsumInfoRepo.class,
            PropagationExecutorConfig.class,
            PropagationProperties.class,
            VsumProperties.class)) {
      assertThat(context.getBeanNamesForType(type)).as(type.getSimpleName()).hasSize(1);
    }
  }
}
