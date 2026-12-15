package tools.vitruv.framework.remote.modules.vsums.model.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.vitruv.framework.remote.modules.users.model.services.MentionKind;
import tools.vitruv.framework.remote.platformcommons.entities.BaseEntity;

/**
 * One {@code @tag} found in a comment when it was saved: a user or a metamodel. Metamodel tags are
 * expanded to users when read, so later changes to who knows a metamodel are reflected.
 */
@Entity
@Table(name = "inconsistency-comment-mentions")
@NoArgsConstructor
@Getter
@Setter
public class InconsistencyCommentMention extends BaseEntity {

  private UUID commentId;

  @Enumerated(EnumType.STRING)
  private MentionKind kind;

  /**
   * Canonical username for {@link MentionKind#USER}, metamodel name for {@link
   * MentionKind#METAMODEL}.
   */
  private String targetName;

  /**
   * First-appearance order in the comment body, starting at 0. GET uses this so {@code @alice} then
   * {@code @model} stays in that order. Default 0 lets Hibernate add the column when older mention
   * rows already exist.
   */
  @Column(nullable = false, columnDefinition = "integer not null default 0")
  private int position;

  /** Identity is the database id, as for every entity; the added fields do not change it. */
  @Override
  public boolean equals(Object other) {
    return super.equals(other);
  }

  @Override
  public int hashCode() {
    return super.hashCode();
  }
}
