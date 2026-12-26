package net.runelite.client.plugins.worldhopper.ping;

import java.io.FileDescriptor;
import javax.annotation.Nullable;
import net.runelite.http.api.worlds.World;

/**
 * World Hopper's ping, which measures nothing here: the fetched worlds are Jagex's servers, which this client never contacts,
 * not even to resolve a name. RuneLite's also needs JNA, which Android lacks. -1 is its own "no answer": the panel shows "-".
 */
public class Ping
{
	@Deprecated
	public static int ping(World world)
	{
		return -1;
	}

	public static int ping(World world, boolean useTcpPing)
	{
		return -1;
	}

	/** The game socket's statistics: null, as RuneLite's on a system it cannot ask. */
	@Nullable
	public static TCPInfo getTCPInfo(FileDescriptor fd)
	{
		return null;
	}
}
