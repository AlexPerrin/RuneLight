package hubtest;

import com.google.gson.Gson;
import com.google.inject.Injector;
import com.google.inject.Provides;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

/** Does nothing but run: to be installed, updated and removed. It leaves in the host what plugins do, which must go with it (Forget). */
@PluginDescriptor(name = "Hub Test Greeter", description = "Says hello in the log")
public class HubTestGreeter extends Plugin {
    @Singleton static class Words { String hello; }
    interface Voice {}
    static class Place { final String name; Place(String name) { this.name = name; } }

    static class Speaker { @Inject Place from; @Inject Speaker(Place from) {} }

    static Injector kept;
    @Inject private Words words;
    @Inject private Gson gson;
    @Inject private EventBus events;
    @com.google.inject.Inject(optional = true) private Voice voice;

    @Provides Place place() { return new Place("version VERSION"); }

    @Override protected void startUp() {
        kept = injector.createChildInjector(b -> b.bind(Voice.class).toInstance(new Voice() {}));
        events.register(GameTick.class, t -> words.hello = "hello", 0);   // and never taken back
        words.hello = gson.fromJson("{\"hello\":\"hello\"}", Words.class).hello;
        org.slf4j.LoggerFactory.getLogger(getClass()).info("{} from {}", words.hello, injector.getInstance(Speaker.class).from.name);
    }
}
