package net.runelite.client.game;

import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.runelite.http.api.RuneLiteAPI;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldRegion;
import net.runelite.http.api.worlds.WorldResult;
import net.runelite.http.api.worlds.WorldType;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * RuneLite's WorldClient (same GET of worlds.js), but a world type or region that the api names and our http-api lacks is left
 * out of its world: RuneLite's own parsing puts a null for the type into the world's EnumSet, which throws and loses the whole list.
 */
public class WorldClient
{
	private final OkHttpClient client;
	private final HttpUrl apiBase;

	public WorldClient(OkHttpClient client, HttpUrl apiBase)
	{
		this.client = client;
		this.apiBase = apiBase;
	}

	public WorldResult lookupWorlds() throws IOException
	{
		HttpUrl url = apiBase.newBuilder().addPathSegment("worlds.js").build();
		Answer answer;
		try (Response response = client.newCall(new Request.Builder().url(url).build()).execute())
		{
			if (!response.isSuccessful())
			{
				throw new IOException("unsuccessful response looking up worlds: " + response.code());
			}
			answer = RuneLiteAPI.GSON.fromJson(new InputStreamReader(response.body().byteStream(), StandardCharsets.UTF_8), Answer.class);
		}
		catch (JsonParseException ex)
		{
			throw new IOException(ex);
		}
		if (answer == null || answer.worlds == null || answer.worlds.contains(null))
		{
			throw new IOException("no world list in the answer");
		}
		List<World> worlds = new ArrayList<>();
		for (Entry e : answer.worlds)
		{
			worlds.add(e.world());
		}
		WorldResult result = new WorldResult();
		result.setWorlds(worlds);
		return result;
	}

	private static class Answer
	{
		List<Entry> worlds;
	}

	private static class Entry
	{
		int id;
		List<String> types;
		String address;
		String activity;
		String region;
		int players;

		World world()
		{
			EnumSet<WorldType> known = EnumSet.noneOf(WorldType.class);
			if (types != null)
			{
				for (WorldType t : WorldType.values())
				{
					if (types.contains(t.name()))
					{
						known.add(t);
					}
				}
			}
			return World.builder().id(id).types(known).address(address).activity(activity).region(named(region)).players(players).build();
		}
	}

	private static WorldRegion named(String region)
	{
		for (WorldRegion r : WorldRegion.values())
		{
			if (r.name().equals(region))
			{
				return r;
			}
		}
		return null;
	}
}
