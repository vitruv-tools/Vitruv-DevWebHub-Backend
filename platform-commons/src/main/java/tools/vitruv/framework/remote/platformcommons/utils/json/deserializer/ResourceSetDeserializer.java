package tools.vitruv.framework.remote.platformcommons.utils.json.deserializer;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.io.IOException;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.ResourceSet;
import tools.vitruv.framework.remote.platformcommons.utils.ResourceUtils;
import tools.vitruv.framework.remote.platformcommons.utils.json.IdTransformation;
import tools.vitruv.framework.remote.platformcommons.utils.json.JsonFieldName;
import tools.vitruv.framework.remote.platformcommons.utils.json.JsonMapper;

/** A deserializer for {@link ResourceSet}. */
public class ResourceSetDeserializer extends JsonDeserializer<ResourceSet> {
  private final IdTransformation transformation;
  private final JsonMapper mapper;

  /**
   * Creates a new ResourceSetDeserializer.
   *
   * @param mapper The json mapper to be used.
   * @param transformation the id transformation to be used
   */
  public ResourceSetDeserializer(JsonMapper mapper, IdTransformation transformation) {
    this.transformation = transformation;
    this.mapper = mapper;
  }

  @Override
  public ResourceSet deserialize(JsonParser parser, DeserializationContext context)
      throws IOException {
    var rootNode = (ArrayNode) parser.getCodec().readTree(parser);

    var resourceSet = ResourceUtils.createJsonResourceSet();
    for (var e : rootNode) {
      var uriText = e.get(JsonFieldName.URI).asText();
      var local = URI.createURI(uriText);
      if (!transformation.isWithinVsum(local)) {
        throw JsonMappingException.from(parser, "Invalid resource URI: " + uriText);
      }
      // Resources stay in memory. Model files are written only by Vitruv after a successful
      // propagation; saving here would let any client write files to arbitrary paths.
      mapper.deserializeResource(
          e.get(JsonFieldName.CONTENT).toString(),
          transformation.toGlobal(local).toString(),
          resourceSet);
    }
    return resourceSet;
  }
}
