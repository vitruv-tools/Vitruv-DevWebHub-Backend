package tools.vitruv.framework.remote.coreapi;

import java.util.Map;
import java.util.UUID;

/**
 * A propagation that waits for user input and is parked.
 *
 * @param vsumId the VSUM of the propagation
 * @param vsumName the name of the VSUM
 * @param taskId the propagation task
 * @param viewId the view the propagation started from
 * @param message the message of the pending question, or null if there is none
 * @param interactionPayload the pending question as JSON-ready map; empty if there is none
 * @param encodedResourceSet the resource set submitted with the update, else the serialized view;
 *     null if serializing failed
 * @param viewTypeName the name of the view type; null if serializing failed
 */
public record ParkedPropagation(
    UUID vsumId,
    String vsumName,
    UUID taskId,
    UUID viewId,
    String message,
    Map<String, Object> interactionPayload,
    String encodedResourceSet,
    String viewTypeName) {}
