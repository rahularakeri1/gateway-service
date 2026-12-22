package org.openphc.cce.gateway.exception;

public class GatewayBusinessException extends RuntimeException {

  public GatewayBusinessException(String message) {
    super(message);
  }

  public GatewayBusinessException(String message, Throwable cause) {
    super(message, cause);
  }

  public GatewayBusinessException(Throwable cause) {
    super(cause);
  }

  public GatewayBusinessException(
      String message, Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
    super(message, cause, enableSuppression, writableStackTrace);
  }
}
