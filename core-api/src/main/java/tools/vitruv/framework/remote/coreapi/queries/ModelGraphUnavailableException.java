package tools.vitruv.framework.remote.coreapi.queries;

/** Thrown when a VSUM cannot be loaded or gives no selector for a model graph. */
public class ModelGraphUnavailableException extends RuntimeException {

  /**
   * Creates the exception.
   *
   * @param message the message of the cause, or its class name if it has none
   * @param cause the failure of loading the VSUM or creating the selector
   */
  public ModelGraphUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
