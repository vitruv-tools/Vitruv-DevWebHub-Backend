package tools.vitruv.framework.remote.modules.vsums.usecases;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.vitruv.framework.remote.coreapi.queries.Snapshot;
import tools.vitruv.framework.remote.coreapi.queries.SnapshotQueries;
import tools.vitruv.framework.remote.coreapi.queries.SnapshotSummary;
import tools.vitruv.framework.remote.coreapi.queries.TaskQueries;
import tools.vitruv.framework.remote.coreapi.queries.TaskStatusView;
import tools.vitruv.framework.remote.coreapi.queries.ViewQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumQueries;
import tools.vitruv.framework.remote.coreapi.queries.VsumSummary;
import tools.vitruv.framework.remote.identityapi.KnowledgeCatalog;
import tools.vitruv.framework.remote.modules.users.model.services.MentionService;
import tools.vitruv.framework.remote.modules.vsums.model.entities.InconsistencyComment;
import tools.vitruv.framework.remote.modules.vsums.model.entities.InconsistencyCommentMention;
import tools.vitruv.framework.remote.modules.vsums.model.entities.InconsistencyCommentMentionRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.InconsistencyCommentRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistency;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyRepo;
import tools.vitruv.framework.remote.modules.vsums.model.entities.OpenInconsistencyState;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.CommentMentionResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.CreateInconsistencyCommentRequest;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.InconsistencyCommentResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.InconsistencyModelSnapshotResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.OpenInconsistencyResponse;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.RecordInconsistencyResolutionRequest;
import tools.vitruv.framework.remote.modules.vsums.usecases.dtos.ViewUpdateSummaryResponse;

/** Use cases for listing, commenting on, resolving, and visualizing parked inconsistencies. */
@Service
@RequiredArgsConstructor
public class InconsistencyUseCases {

  private final OpenInconsistencyRepo openInconsistencyRepo;
  private final InconsistencyCommentRepo inconsistencyCommentRepo;
  private final SnapshotQueries snapshotQueries;
  private final VsumQueries vsumQueries;
  private final ViewQueries viewQueries;
  private final TaskQueries taskQueries;
  private final InconsistencyModelSnapshotEnricher modelSnapshotEnricher;
  private final KnowledgeCatalog knowledgeCatalog;
  private final InconsistencyCommentMentionRepo inconsistencyCommentMentionRepo;
  private final MentionService mentionService;
  private final ObjectMapper objectMapper;

  /**
   * Lists inconsistencies. When {@code state} is null or blank, returns OPEN only (hub default).
   * Pass {@code ALL} for every state.
   */
  public List<OpenInconsistencyResponse> list(String state) {
    reconcileStaleOpenInconsistencies();
    if (state == null || state.isBlank() || "OPEN".equalsIgnoreCase(state)) {
      return openInconsistencyRepo
          .findByStateOrderByCreatedAtDesc(OpenInconsistencyState.OPEN)
          .stream()
          .map(this::toResponse)
          .toList();
    }
    if ("ALL".equalsIgnoreCase(state)) {
      return openInconsistencyRepo.findAllByOrderByCreatedAtDesc().stream()
          .map(this::toResponse)
          .toList();
    }
    OpenInconsistencyState parsed = parseState(state);
    return openInconsistencyRepo.findByStateOrderByCreatedAtDesc(parsed).stream()
        .map(this::toResponse)
        .toList();
  }

  /** Returns all inconsistencies in state OPEN. */
  public List<OpenInconsistencyResponse> listOpen() {
    return list("OPEN");
  }

  /**
   * Returns the inconsistency with the given id.
   *
   * @throws ResponseStatusException with status 404 if no such inconsistency exists
   */
  public OpenInconsistencyResponse get(UUID id) {
    reconcileStaleOpenInconsistencies();
    return toResponse(getEntityOrThrow(id));
  }

  /** Returns the inconsistency with the given id, or empty if no such inconsistency exists. */
  public Optional<OpenInconsistencyResponse> find(UUID id) {
    reconcileStaleOpenInconsistencies();
    return openInconsistencyRepo.findById(id).map(this::toResponse);
  }

  /**
   * Creates an OPEN inconsistency for a parked propagation task, or returns the existing OPEN one
   * for the same task.
   *
   * @throws ResponseStatusException with status 409 if the VSUM already has an OPEN inconsistency
   *     for a different task
   */
  public OpenInconsistency createOpen(
      UUID vsumId,
      String vsumName,
      UUID taskId,
      UUID viewId,
      String title,
      String message,
      Map<String, Object> interaction) {
    openInconsistencyRepo
        .findByVsumIdAndState(vsumId, OpenInconsistencyState.OPEN)
        .ifPresent(
            existing -> {
              if (!existing.getTaskId().equals(taskId)) {
                throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "VSUM already has an open inconsistency (task " + existing.getTaskId() + ")");
              }
            });

    var existingForTask =
        openInconsistencyRepo.findByTaskIdAndState(taskId, OpenInconsistencyState.OPEN);
    if (existingForTask.isPresent()) {
      return existingForTask.get();
    }

    OpenInconsistency entity = new OpenInconsistency();
    entity.setVsumId(vsumId);
    entity.setVsumName(vsumName);
    entity.setTaskId(taskId);
    entity.setViewId(viewId);
    entity.setTitle(title != null && !title.isBlank() ? title : "Pending user interaction");
    entity.setMessage(message);
    entity.setInteractionJson(writeInteractionJson(interaction));
    entity.setState(OpenInconsistencyState.OPEN);
    entity.setCreatedAt(Instant.now());
    return openInconsistencyRepo.save(entity);
  }

  /** Returns whether the given VSUM has an inconsistency in state OPEN. */
  public boolean hasOpenForVsum(UUID vsumId) {
    return openInconsistencyRepo
        .findByVsumIdAndState(vsumId, OpenInconsistencyState.OPEN)
        .isPresent();
  }

  /** Marks the OPEN inconsistency of the given propagation task as RESOLVED, if there is one. */
  public void markResolvedByTaskId(UUID taskId) {
    openInconsistencyRepo
        .findByTaskIdAndState(taskId, OpenInconsistencyState.OPEN)
        .ifPresent(
            entity -> {
              entity.setState(OpenInconsistencyState.RESOLVED);
              entity.setResolvedAt(Instant.now());
              openInconsistencyRepo.save(entity);
            });
  }

  /**
   * Marks the OPEN inconsistency of the given propagation task as FAILED, if there is one, and
   * replaces its message with the error message when one is given.
   */
  public void markFailedByTaskId(UUID taskId, String errorMessage) {
    openInconsistencyRepo
        .findByTaskIdAndState(taskId, OpenInconsistencyState.OPEN)
        .ifPresent(
            entity -> {
              entity.setState(OpenInconsistencyState.FAILED);
              entity.setResolvedAt(Instant.now());
              if (errorMessage != null && !errorMessage.isBlank()) {
                entity.setMessage(errorMessage);
              }
              openInconsistencyRepo.save(entity);
            });
  }

  /**
   * Propagation tasks live in memory only. After a server restart, OPEN rows may reference tasks
   * that no longer exist and cannot be resolved from the hub.
   */
  private void reconcileStaleOpenInconsistencies() {
    for (OpenInconsistency entity :
        openInconsistencyRepo.findByStateOrderByCreatedAtDesc(OpenInconsistencyState.OPEN)) {
      if (taskQueries.status(entity.getTaskId()).isEmpty()) {
        markFailedByTaskId(
            entity.getTaskId(),
            "Propagation task lost after server restart. "
                + "Go to the editor, apply an update, and park a new inconsistency.");
      }
    }
  }

  /** Returns the comments of the given inconsistency, oldest first. */
  public List<InconsistencyCommentResponse> listComments(UUID inconsistencyId) {
    getEntityOrThrow(inconsistencyId);
    List<InconsistencyComment> comments =
        inconsistencyCommentRepo.findByInconsistencyIdOrderByCreatedAtAsc(inconsistencyId);
    if (comments.isEmpty()) {
      return List.of();
    }
    Map<UUID, List<InconsistencyCommentMention>> mentionsByComment = new HashMap<>();
    for (InconsistencyCommentMention row :
        inconsistencyCommentMentionRepo.findByCommentIdInOrderByCommentIdAscPositionAsc(
            comments.stream().map(InconsistencyComment::getId).toList())) {
      mentionsByComment.computeIfAbsent(row.getCommentId(), id -> new ArrayList<>()).add(row);
    }
    // Resolve each distinct tag once for the whole thread, then reuse it in every comment.
    // The map is local to this call, so later changes to knowledge show up on the next listing.
    Set<MentionService.Mention> distinct = new LinkedHashSet<>();
    for (List<InconsistencyCommentMention> rows : mentionsByComment.values()) {
      for (InconsistencyCommentMention row : rows) {
        distinct.add(toMention(row));
      }
    }
    Map<MentionService.Mention, CommentMentionResponse> resolved = new HashMap<>();
    for (MentionService.ResolvedMention mention : mentionService.resolve(distinct)) {
      resolved.put(
          new MentionService.Mention(mention.kind(), mention.name()),
          new CommentMentionResponse(
              mention.kind(), mention.name(), mention.label(), mention.users()));
    }
    return comments.stream()
        .map(
            comment ->
                toCommentResponse(
                    comment,
                    mentionsByComment.getOrDefault(comment.getId(), List.of()).stream()
                        .map(row -> resolved.get(toMention(row)))
                        .toList()))
        .toList();
  }

  /**
   * Adds a comment and stores the {@code @tags} found in its text.
   *
   * @param inconsistencyId the inconsistency to comment on
   * @param request the comment text and author
   * @return the saved comment with its resolved tags
   */
  @Transactional
  public InconsistencyCommentResponse addComment(
      UUID inconsistencyId, CreateInconsistencyCommentRequest request) {
    getEntityOrThrow(inconsistencyId);
    if (request == null || request.body() == null || request.body().isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Comment body is required");
    }
    String author =
        request.author() != null && !request.author().isBlank()
            ? request.author().trim()
            : "anonymous";
    return saveComment(inconsistencyId, author, request.body().trim());
  }

  /**
   * Stores a comment and its tags. Every path that writes a comment goes through here, so a tag in
   * the text is always stored apart from it. Tags are parsed here, not in the browser.
   */
  private InconsistencyCommentResponse saveComment(
      UUID inconsistencyId, String author, String body) {
    InconsistencyComment comment = new InconsistencyComment();
    comment.setInconsistencyId(inconsistencyId);
    comment.setAuthor(author);
    comment.setBody(body);
    comment.setCreatedAt(Instant.now());
    InconsistencyComment saved = inconsistencyCommentRepo.save(comment);

    List<InconsistencyCommentMention> rows = new ArrayList<>();
    List<MentionService.Mention> mentions = mentionService.parse(saved.getBody());
    for (int index = 0; index < mentions.size(); index++) {
      MentionService.Mention mention = mentions.get(index);
      InconsistencyCommentMention row = new InconsistencyCommentMention();
      row.setCommentId(saved.getId());
      row.setKind(mention.kind());
      row.setTargetName(mention.name());
      row.setPosition(index);
      rows.add(row);
    }
    List<InconsistencyCommentMention> savedRows = inconsistencyCommentMentionRepo.saveAll(rows);
    List<CommentMentionResponse> responses =
        mentionService
            .resolve(savedRows.stream().map(InconsistencyUseCases::toMention).toList())
            .stream()
            .map(
                mention ->
                    new CommentMentionResponse(
                        mention.kind(), mention.name(), mention.label(), mention.users()))
            .toList();
    return toCommentResponse(saved, responses);
  }

  private static MentionService.Mention toMention(InconsistencyCommentMention row) {
    return new MentionService.Mention(row.getKind(), row.getTargetName());
  }

  /** Returns summaries of the view updates of the inconsistency's VSUM, newest first. */
  public List<ViewUpdateSummaryResponse> listViewUpdates(UUID inconsistencyId) {
    OpenInconsistency entity = getEntityOrThrow(inconsistencyId);
    return snapshotQueries.summaries(entity.getVsumId()).stream()
        .map(this::toViewUpdateSummary)
        .toList();
  }

  /**
   * Records how an inconsistency was resolved and adds a comment saying so, with its tags.
   *
   * @param inconsistencyId the resolved inconsistency
   * @param request who resolved it, the chosen option and an optional message
   * @return the updated inconsistency
   */
  @Transactional
  public OpenInconsistencyResponse recordResolution(
      UUID inconsistencyId, RecordInconsistencyResolutionRequest request) {
    OpenInconsistency entity = getEntityOrThrow(inconsistencyId);
    if (request == null || request.resolvedBy() == null || request.resolvedBy().isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resolvedBy is required");
    }
    if (request.choice() == null || request.choice().isBlank()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "choice is required");
    }

    entity.setResolvedBy(request.resolvedBy().trim());
    entity.setResolutionChoice(request.choice().trim());
    String comment = request.comment();
    entity.setResolutionComment(comment != null && !comment.isBlank() ? comment.trim() : null);
    if (entity.getResolvedAt() == null) {
      entity.setResolvedAt(Instant.now());
    }
    openInconsistencyRepo.save(entity);

    StringBuilder body = new StringBuilder();
    body.append("Resolved this inconsistency.\n");
    body.append("Resolver: ").append(entity.getResolvedBy()).append('\n');
    body.append("Selected choice: ").append(entity.getResolutionChoice());
    if (entity.getResolutionComment() != null && !entity.getResolutionComment().isBlank()) {
      body.append('\n').append("Resolution message: ").append(entity.getResolutionComment());
    }
    saveComment(entity.getId(), entity.getResolvedBy(), body.toString());

    return toResponse(entity);
  }

  /**
   * Returns the model resource set for hub visualization. For OPEN inconsistencies, prefers the
   * committed resource set from propagation (includes user edits), then the live parked view, then
   * the snapshot captured at park time.
   */
  public InconsistencyModelSnapshotResponse getModelSnapshot(UUID inconsistencyId) {
    OpenInconsistency entity = getEntityOrThrow(inconsistencyId);

    if (entity.getState() == OpenInconsistencyState.OPEN && entity.getTaskId() != null) {
      TaskStatusView task = taskQueries.status(entity.getTaskId()).orElse(null);
      if (task != null) {
        String committed = task.committedResourceSet();
        if (committed != null && !committed.isBlank() && !"[]".equals(committed.trim())) {
          return toModelSnapshotFromEncoded(
              entity,
              committed,
              resolveViewTypeName(entity),
              Instant.now(),
              "Showing model committed when propagation started.");
        }
      }
    }

    if (entity.getState() == OpenInconsistencyState.OPEN && entity.getViewId() != null) {
      try {
        // The view type first: if the view closes in between, there is nothing to serialize.
        String viewTypeName = viewQueries.viewTypeName(entity.getViewId()).orElse(null);
        String encoded = viewQueries.serializedResourceSet(entity.getViewId()).orElse(null);
        if (encoded != null && !encoded.isBlank() && !"[]".equals(encoded.trim())) {
          return toModelSnapshotFromEncoded(
              entity,
              encoded,
              viewTypeName,
              Instant.now(),
              "Showing current model while propagation is parked.");
        }
      } catch (RuntimeException e) {
        // Fall back to the snapshot captured at park time.
      }
    }

    if (entity.getModelSnapshotEncodedResourceSet() != null
        && !entity.getModelSnapshotEncodedResourceSet().isBlank()) {
      return toModelSnapshotFromEncoded(
          entity,
          entity.getModelSnapshotEncodedResourceSet(),
          entity.getModelSnapshotViewTypeName(),
          entity.getCreatedAt(),
          "Showing model captured when this inconsistency was parked.");
    }

    Snapshot update = snapshotQueries.latest(entity.getVsumId()).orElse(null);

    if (update != null
        && update.encodedResourceSet() != null
        && !update.encodedResourceSet().isBlank()) {
      return toModelSnapshot(entity, update, "Showing latest saved view snapshot.");
    }

    // Do not touch the live view while propagation is parked — the worker thread holds it.
    if (entity.getState() == OpenInconsistencyState.OPEN) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND,
          "No model snapshot for VSUM "
              + entity.getVsumId()
              + ". Park the inconsistency again so the model is captured at park time.");
    }

    if (entity.getViewId() != null) {
      String viewTypeName;
      String encoded;
      try {
        viewTypeName = viewQueries.viewTypeName(entity.getViewId()).orElse(null);
        encoded = viewQueries.serializedResourceSet(entity.getViewId()).orElse(null);
      } catch (RuntimeException e) {
        throw new ResponseStatusException(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Could not read open view for visualization: " + e.getMessage());
      }
      if (encoded != null && !encoded.isBlank() && !"[]".equals(encoded.trim())) {
        return toModelSnapshotFromEncoded(
            entity,
            encoded,
            viewTypeName,
            Instant.now(),
            "Showing current open view (propagation paused at user interaction).");
      }
    }

    throw new ResponseStatusException(
        HttpStatus.NOT_FOUND,
        "No model snapshot for VSUM "
            + entity.getVsumId()
            + ". Open the editor, apply an update, then park the inconsistency again.");
  }

  private InconsistencyModelSnapshotResponse toModelSnapshot(
      OpenInconsistency entity, Snapshot update, String note) {
    return toModelSnapshotFromEncoded(
        entity,
        update.encodedResourceSet(),
        update.viewTypeName(),
        update.timestamp(),
        note
            + (update.viewTypeName() != null
                ? " View type '" + update.viewTypeName() + "'."
                : ""));
  }

  private InconsistencyModelSnapshotResponse toModelSnapshotFromEncoded(
      OpenInconsistency entity,
      String encodedResourceSet,
      String viewTypeName,
      Instant snapshotTimestamp,
      String note) {
    if (encodedResourceSet == null || encodedResourceSet.isBlank()) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Model snapshot is empty");
    }

    String enriched = modelSnapshotEnricher.enrich(encodedResourceSet, entity.getMessage());
    if (enriched == null || enriched.isBlank()) {
      enriched = encodedResourceSet;
    }

    String metamodelName = metamodelName(entity);

    return new InconsistencyModelSnapshotResponse(
        entity.getId(),
        entity.getVsumId(),
        entity.getVsumName(),
        metamodelName,
        viewTypeName,
        snapshotTimestamp,
        note + (viewTypeName != null ? " View type '" + viewTypeName + "'." : ""),
        enriched);
  }

  private String resolveViewTypeName(OpenInconsistency entity) {
    if (entity.getModelSnapshotViewTypeName() != null
        && !entity.getModelSnapshotViewTypeName().isBlank()) {
      return entity.getModelSnapshotViewTypeName();
    }
    return viewQueries.viewTypeName(entity.getViewId()).orElse(null);
  }

  private String metamodelName(OpenInconsistency entity) {
    return vsumQueries.find(entity.getVsumId()).map(VsumSummary::metamodelName).orElse(null);
  }

  private OpenInconsistency getEntityOrThrow(UUID id) {
    return openInconsistencyRepo
        .findById(id)
        .orElseThrow(
            () ->
                new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Inconsistency not found: " + id));
  }

  private OpenInconsistencyState parseState(String state) {
    try {
      return OpenInconsistencyState.valueOf(state.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Unknown state '" + state + "'; use OPEN, RESOLVED, FAILED, or ALL");
    }
  }

  private OpenInconsistencyResponse toResponse(OpenInconsistency entity) {
    String metamodelName = metamodelName(entity);
    return new OpenInconsistencyResponse(
        entity.getId(),
        entity.getVsumId(),
        entity.getTaskId(),
        entity.getViewId(),
        entity.getVsumName(),
        metamodelName,
        entity.getTitle(),
        entity.getMessage(),
        readInteractionJson(entity.getInteractionJson()),
        entity.getState(),
        entity.getCreatedAt(),
        entity.getResolvedAt(),
        entity.getResolvedBy(),
        entity.getResolutionChoice(),
        entity.getResolutionComment(),
        involvedMetamodels(metamodelName));
  }

  private List<String> involvedMetamodels(String providerName) {
    try {
      return knowledgeCatalog.packageNamesForProvider(providerName);
    } catch (RuntimeException e) {
      return List.of();
    }
  }

  private InconsistencyCommentResponse toCommentResponse(
      InconsistencyComment comment, List<CommentMentionResponse> mentionResponses) {
    return new InconsistencyCommentResponse(
        comment.getId(),
        comment.getInconsistencyId(),
        comment.getAuthor(),
        comment.getBody(),
        comment.getCreatedAt(),
        mentionResponses);
  }

  private ViewUpdateSummaryResponse toViewUpdateSummary(SnapshotSummary update) {
    return new ViewUpdateSummaryResponse(
        update.id(),
        update.vsumId(),
        update.viewTypeName(),
        update.selectedObjectEClassNames(),
        update.timestamp(),
        update.resourceSetLength());
  }

  private String writeInteractionJson(Map<String, Object> interaction) {
    if (interaction == null) {
      return null;
    }
    try {
      return objectMapper.writeValueAsString(interaction);
    } catch (JsonProcessingException e) {
      throw new ResponseStatusException(
          HttpStatus.INTERNAL_SERVER_ERROR, "Failed to store interaction JSON");
    }
  }

  private Map<String, Object> readInteractionJson(String json) {
    if (json == null || json.isBlank()) {
      return Collections.emptyMap();
    }
    try {
      return objectMapper.readValue(json, new TypeReference<>() {});
    } catch (JsonProcessingException e) {
      return Collections.emptyMap();
    }
  }
}
