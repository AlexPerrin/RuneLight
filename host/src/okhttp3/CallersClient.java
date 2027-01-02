package okhttp3;

import java.util.function.Supplier;

/**
 * The plugin host's, not OkHttp's (in its package for the constructor): the one client every plugin is given, which is to each caller
 * the client made for it. So what a plugin may reach goes with the plugin, however it came by the client.
 */
public final class CallersClient extends OkHttpClient {
  private final Supplier<OkHttpClient> callers;

  /** callers: the client of the plugin that is calling, null when none of its own. */
  public CallersClient(Builder builder, Supplier<OkHttpClient> callers) {
    super(builder);
    this.callers = callers;
  }

  @Override public Call newCall(Request request) {
    OkHttpClient c = callers.get();
    return c == null ? super.newCall(request) : c.newCall(request);
  }

  @Override public Builder newBuilder() {
    OkHttpClient c = callers.get();
    return c == null ? super.newBuilder() : c.newBuilder();
  }
}
