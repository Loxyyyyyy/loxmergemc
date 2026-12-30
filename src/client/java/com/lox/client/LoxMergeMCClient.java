package com.lox.client;

import com.google.gson.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.scores.*;
import org.lwjgl.glfw.GLFW;

import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.Map;
import java.util.HashMap;
import java.util.Comparator;
import java.util.*;
import java.util.regex.*;

public class LoxMergeMCClient implements ClientModInitializer {
	private static final String URL = "https://mergemc.net/worth/data/prices.json";
	private static final int CREAM = 0xFFFFF1D0, GREEN = 0xFF7BC47F; // main colors
	private static final HttpClient HTTP = HttpClient.newHttpClient();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("loxmergemc.json");

	// Edit these to change what counts as farmable
	private static final Set<String> FARMABLE = Set.of(("wheat wheat_seeds carrot potato baked_potato beetroot "
			+ "beetroot_seeds melon melon_slice melon_seeds pumpkin pumpkin_seeds sugar_cane sugar bamboo bamboo_block "
			+ "cactus kelp nether_wart cocoa_beans sweet_berries glow_berries apple moss_block moss_carpet big_dripleaf "
			+ "hanging_roots azalea flowering_azalea azalea_leaves flowering_azalea_leaves mangrove_propagule "
			+ "brown_mushroom red_mushroom sea_pickle vine short_grass fern seagrass glow_lichen poppy dandelion "
			+ "azure_bluet oxeye_daisy cornflower red_tulip orange_tulip white_tulip pink_tulip lily_of_the_valley "
			+ "rose_bush lilac peony sunflower pink_petals wildflowers bush firefly_bush tall_grass large_fern "
			+ "pale_moss_block pale_moss_carpet pale_hanging_moss mangrove_roots twisting_vines weeping_vines "
			+ "crimson_fungus warped_fungus crimson_roots warped_roots nether_sprouts nether_wart_block "
			+ "warped_wart_block shroomlight mushroom_stem brown_mushroom_block red_mushroom_block cobblestone stone basalt "
			// crafted from wood or cobblestone
			+ "stick chest trapped_chest barrel crafting_table composter bowl ladder lever furnace stonecutter").split(" "));
	private static final String FARM_PATTERN = "\\w+_wool"
			+ "|(stripped_)?(oak|spruce|birch|jungle|acacia|dark_oak|mangrove|cherry|pale_oak|bamboo|crimson|warped)_"
			+ "(log|stem|block|wood|hyphae|leaves|sapling|planks|slab|stairs|button|pressure_plate|fence|fence_gate"
			+ "|door|trapdoor|sign|hanging_sign|boat|chest_boat|raft|shelf|mosaic|mosaic_slab|mosaic_stairs)"
			+ "|(mossy_)?cobblestone(_slab|_stairs|_wall)?|(mossy_)?stone_brick\\w*"
			+ "|stone_(slab|stairs|button|pressure_plate)|smooth_stone(_slab)?";

	private static boolean farmable(String id) {
		String name = id.replace("minecraft:", "");
		return FARMABLE.contains(name) || name.matches(FARM_PATTERN);
	}

	record Seller(String name, double units) {}
	record Price(String id, double price, double h1, double d1, double d7, double d30,
				 double sold, double paid, double allPaid, List<Seller> sellers,
				 double allUnits, long lastSold) {}

	static class Config {
		LinkedHashSet<String> favorites = new LinkedHashSet<>();
		LinkedHashSet<String> hud = new LinkedHashSet<>();
		Map<String, Double> base = new HashMap<>();
		boolean hudOn = true, hudBg = true;
		List<Visit> visits = new ArrayList<>(); // newest first
		boolean viewerAlert = true;
		int spectators = 1; // 0 = off, 1 = list, 2 = list and pop-ups
		String[] macros = new String[MACRO_COUNT];
		String treesPerHour = "", goal = "", boneMeal = "";
		boolean fortune, autoKick;
		int kickMode; // auto kick: 0 everyone, 1 everyone but the whitelist, 2 only the blacklist
		LinkedHashSet<String> friends = new LinkedHashSet<>(), banned = new LinkedHashSet<>(); // player names
		boolean goalDone, effects = false, scratch = true;
		int version; // used to tidy old settings once
		boolean infoHud = true, hudCoords = true, hudChunk = true, hudFacing = true, hudBiome, hudLight, hudFps;
		int hudCorner; // 0 top left, 1 top right, 2 bottom left, 3 bottom right
		boolean chunkBorders, lightSpots, boxPreview = true;
		String sellItems = "bone"; // what auto sell puts in the /sell menu
		boolean autoWalk; // box miner walks to blocks that are out of reach
		boolean fastXp = true; // bottles in the off hand repair the tool in your main hand
		boolean autoReconnect = true; // join again after being disconnected, then /is
		int placeSpeed = 3; // blocks fast place puts down each tick
		LinkedHashSet<String> placeList = new LinkedHashSet<>(); // the only blocks fast place may use
		boolean minerContainers; // may the box miner break chests, hoppers and the like
		int minerSpeed = 3; // instant-mine blocks broken each tick
		int minerMode; // box miner: 0 all blocks, 1 only the whitelist, 2 all but the blacklist
		LinkedHashSet<String> whitelist = new LinkedHashSet<>(), blacklist = new LinkedHashSet<>();
		boolean shears = false, craftLogs = true;
		Set<String> hiddenTabs = new HashSet<>();
		int airX = 0, airY = 20, airSize = 100; // offset from the crosshair, and size in percent
		int airJumps = 5; // your maximum, 0 = tracker off
		int x = 4, y = 4, alert = 5, size = 100;
		boolean tooltips = true, chestValue = true, sessionHud = true, farmCrafts = true;
		Map<String, Double> targets = new HashMap<>();
		Map<String, Double> mine = new LinkedHashMap<>(); // your own prices, like /orders
		String calcItem, have = "", perHour = "";
	}

	// ingredients: each slot lists the items that fit it
	record Recipe(String out, int count, List<List<String>> slots) {}
	// one batch: materials -> count x id. raw/value are for the whole batch.
	record Craft(String id, int count, Map<String, Integer> materials, double raw, double value, boolean farm, List<String> route) {
		double times() { return raw <= 0 ? 0 : value / raw; }
	}

	private static volatile List<Craft> crafts = List.of(); // cheapest materials
	private static volatile List<Craft> scratch = List.of(); // from the most basic materials, like logs
	private static List<Recipe> recipes;

	private static final Pattern BALANCE = Pattern.compile("(?i)balance\\D*([\\d.,]+\\s*[kmbt]?)");
	// Must start with "Sold", so a player typing it in chat can't fool the tracker
	private static final Pattern SOLD = Pattern.compile(
			"(?i)^\\s*sold ([\\d,]+(?:\\.\\d+)?[kmbt]?)\\b.*? for \\$([\\d,]+(?:\\.\\d+)?[kmbt]?)");
	static double soldMoney, soldItems, lastSale;
	static int sales;
	private static double balance = -1, startBalance;
	private static long sessionStart;
	private static int ticks;

	// Players in spectator mode, null until the first check
	private static List<String> spectators;

	// Who is viewing my island: the sidebar gives the number, the tab list gives likely names
	private static final Pattern VIEWERS = Pattern.compile(
			"(?i)(?:spectat|viewer|viewing|watch)\\w*\\D*(\\d+)|(\\d+)\\D{0,4}(?:spectat|viewer|viewing|watch)");
	private static final Map<String, Long> entered = new LinkedHashMap<>();
	static final List<Visit> open = new ArrayList<>(); // people here right now
	private static final Map<String, Long> gone = new HashMap<>(); // who stopped spectating, and when
	static int viewerCount, unmatched;
	private static long matchUntil, extraSince;

	static class Visit {
		String name;
		long start;
		int seconds;
		transient Set<String> who = new LinkedHashSet<>(); // everyone it could be

		Visit(long start, Collection<String> who) {
			this.start = start;
			this.who.addAll(who);
			rename();
		}

		boolean single() { return who.size() == 1; }

		void rename() { name = who.isEmpty() || who.size() > 3 ? "Someone" : String.join(" or ", who); }
	}

	// Pop-up notifications in the top right corner
	private static class Notice {
		final String text;
		final long length;
		long shown;

		Notice(String text, long length) {
			this.text = text;
			this.length = length;
		}
	}
	private static final List<Notice> notices = new ArrayList<>();

	// Air jump tracker
	static int airUsed, airClock;
	private static final ArrayDeque<Integer> airPresses = new ArrayDeque<>(); // presses waiting for a boost
	static boolean airShow;
	private static boolean wasGround = true, wasDown;
	private static double lastRise;

	private static Config config = new Config();
	private static volatile Map<String, Price> prices = Map.of(); // what the mod shows, your prices included
	private static volatile Map<String, Price> sellPrices = Map.of(); // only the /sell prices from the website
	private static volatile String status = "Loading...";
	private static volatile boolean fresh = false;
	private static volatile long lastFetch = 0;
	private static final Map<String, ItemStack> STACKS = new HashMap<>();
	private static final Map<String, String> NAMES = new HashMap<>();

	@Override
	public void onInitializeClient() {
		load();
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("loxmergemc", "main"));
		KeyMapping open = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.loxmergemc.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));
		KeyMapping tips = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"LoxMergeMC toggle tooltips", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
		KeyMapping chest = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"LoxMergeMC toggle chest value", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));

		for (int i = 0; i < MACRO_COUNT; i++) macroKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"LoxMergeMC macro " + (i + 1), InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));

		KeyMapping camKey = hackKey("LoxMergeMC freecam", category);
		KeyMapping scaffoldKey = hackKey("LoxMergeMC scaffold", category);
		KeyMapping infoKey = hackKey("LoxMergeMC info HUD", category), borderKey = hackKey("LoxMergeMC chunk borders", category),
				spotKey = hackKey("LoxMergeMC light spots", category), xpKey = hackKey("LoxMergeMC fast XP", category), fillKey = hackKey("LoxMergeMC fast place", category);
		KeyMapping mineKey = hackKey("LoxMergeMC area miner", category), kickKey = hackKey("LoxMergeMC kick viewers", category);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("loxnuker").executes(c -> nuker("help"))
						.then(ClientCommands.literal("pos1").executes(c -> nuker("pos1")))
						.then(ClientCommands.literal("pos2").executes(c -> nuker("pos2")))
						.then(ClientCommands.literal("start").executes(c -> nuker("start")))
						.then(ClientCommands.literal("stop").executes(c -> nuker("stop")))
						.then(ClientCommands.literal("clear").executes(c -> nuker("clear")))
						.then(ClientCommands.literal("all").executes(c -> nuker("all")))
						.then(ClientCommands.literal("speed").executes(c -> nuker("speed")))
						.then(ClientCommands.literal("chests").executes(c -> nuker("chests")))
						.then(ClientCommands.literal("walk").executes(c -> nuker("walk")))
						.then(ClientCommands.literal("list").executes(c -> nuker("list")))
						.then(ClientCommands.literal("whitelist").executes(c -> filter("whitelist", null))
								.then(ClientCommands.argument("block", StringArgumentType.greedyString())
										.executes(c -> filter("whitelist", StringArgumentType.getString(c, "block")))))
						.then(ClientCommands.literal("blacklist").executes(c -> filter("blacklist", null))
								.then(ClientCommands.argument("block", StringArgumentType.greedyString())
										.executes(c -> filter("blacklist", StringArgumentType.getString(c, "block")))))
						.then(ClientCommands.literal("remove").executes(c -> filter("remove", null))
								.then(ClientCommands.argument("block", StringArgumentType.greedyString())
										.executes(c -> filter("remove", StringArgumentType.getString(c, "block")))))));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("sell").then(ClientCommands.argument("item", StringArgumentType.greedyString())
						.executes(c -> {
							if (sellItem(StringArgumentType.getString(c, "item"))) return 1;
							// "unknown command" tells Fabric to hand it to the server
							throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().create();
						}))));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("scaffold").executes(c -> {
					toggleScaffold(Minecraft.getInstance());
					return 1;
				})));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("loxkick").executes(c -> kickCommand("list", null))
						.then(ClientCommands.literal("list").executes(c -> kickCommand("list", null)))
						.then(ClientCommands.literal("everyone").executes(c -> kickCommand("everyone", null)))
						.then(ClientCommands.literal("whitelist").executes(c -> kickCommand("whitelist", null))
								.then(ClientCommands.argument("name", StringArgumentType.greedyString())
										.executes(c -> kickCommand("whitelist", StringArgumentType.getString(c, "name")))))
						.then(ClientCommands.literal("blacklist").executes(c -> kickCommand("blacklist", null))
								.then(ClientCommands.argument("name", StringArgumentType.greedyString())
										.executes(c -> kickCommand("blacklist", StringArgumentType.getString(c, "name")))))
						.then(ClientCommands.literal("remove").then(ClientCommands.argument("name", StringArgumentType.greedyString())
								.executes(c -> kickCommand("remove", StringArgumentType.getString(c, "name")))))));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("loxplace").executes(c -> placeCommand("toggle"))
						.then(ClientCommands.literal("pos1").executes(c -> placeCommand("pos1")))
						.then(ClientCommands.literal("pos2").executes(c -> placeCommand("pos2")))
						.then(ClientCommands.literal("start").executes(c -> placeCommand("start")))
						.then(ClientCommands.literal("stop").executes(c -> placeCommand("stop")))
						.then(ClientCommands.literal("clear").executes(c -> placeCommand("clear")))
						.then(ClientCommands.literal("speed").executes(c -> placeCommand("speed")))
						.then(ClientCommands.literal("list").executes(c -> placeCommand("list")))
						.then(ClientCommands.literal("whitelist").executes(c -> fillList(true, null))
								.then(ClientCommands.argument("block", StringArgumentType.greedyString())
										.executes(c -> fillList(true, StringArgumentType.getString(c, "block")))))
						.then(ClientCommands.literal("remove").executes(c -> fillList(false, null))
								.then(ClientCommands.argument("block", StringArgumentType.greedyString())
										.executes(c -> fillList(false, StringArgumentType.getString(c, "block")))))));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("autoreconnect").executes(c -> toggleReconnect())));
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (screen instanceof DisconnectedScreen) ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
				String text = reconnectText();
				if (text != null) g.text(client.font, text, (screen.width - client.font.width(text)) / 2, 12, CREAM);
			});
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("fastxp").executes(c -> toggleXp())));
		// runs just before the game mines what you are looking at: point it at the scaffold block instead
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> {
			aimScaffold(client);
			return false;
		});

		// before the game reads the mouse: in freecam, only let clicks on blocks through
		ClientTickEvents.START_CLIENT_TICK.register(LoxMergeMCClient::guardClicks);
		// never hit or use anything alive from the freecam, it could be your own body
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
				camera != null && player == Minecraft.getInstance().player ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
				camera != null && player == Minecraft.getInstance().player ? InteractionResult.FAIL : InteractionResult.PASS);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			reconnectTick(client); // has to run when you are not on a server
			if (client.player == null) { spectators = null; clearViewers(); forgetHacks(client); return; }
			while (camKey.consumeClick()) toggleFreecam(client);
			while (mineKey.consumeClick()) toggleMiner(client);
			while (scaffoldKey.consumeClick()) toggleScaffold(client);
			while (kickKey.consumeClick()) kickViewers(client);
			hackTick(client);
			while (infoKey.consumeClick()) { config.infoHud ^= true; save(); }
			while (borderKey.consumeClick()) { config.chunkBorders ^= true; save(); }
			while (spotKey.consumeClick()) { config.lightSpots ^= true; save(); }
			while (xpKey.consumeClick()) toggleXp();
			while (fillKey.consumeClick()) toggleFill(client);
			if (client.player != null && client.level != null) {
				xpTick(client);
				placeTick(client);
			}
			overlays(client);
			if (System.currentTimeMillis() - lastFetch > 600_000) fetch();
			if (fresh) { fresh = false; alerts(client); }
			airTick(client.player.onGround() || client.player.isInWater() || client.player.onClimbable()
							|| client.player.isFallFlying() || client.player.getAbilities().instabuild || client.player.isSpectator(),
					client.options.keyJump.isDown(), client.player.getAbilities().flying, client.player.getDeltaMovement().y);
			// viewers are checked every tick so a kick goes out right away
			List<String> lines = sidebar(client);
			home = lines != null && atHome(lines);
			trackSpectators(client, lines);
			autoKick(client);
			if (++ticks % 20 == 0) {
				if (lines != null) trackBalance(lines);
				// once you have used Baltop, keep comparing every hour
				if (ranksWanted && System.currentTimeMillis() - lastRanks > 3_600_000) fetchRanks();
			}
			while (open.consumeClick()) client.gui.setScreen(new PriceScreen());
			for (int i = 0; i < MACRO_COUNT; i++) while (macroKeys[i].consumeClick()) runMacro(client, i);
			while (tips.consumeClick()) {
				config.tooltips ^= true;
				say("Price tooltips " + (config.tooltips ? "§aON" : "§cOFF"));
				save();
			}
			while (chest.consumeClick()) {
				config.chestValue ^= true;
				say("Chest value " + (config.chestValue ? "§aON" : "§cOFF"));
				save();
			}
		});

		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) readSale(message.getString());
		});

		ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
			if (!config.tooltips || stack.isEmpty()) return;
			Price p = prices.get(idOf(stack));
			if (p == null) return;
			String id = idOf(stack);
			if (myPrice(id) == null) lines.add(Component.literal("§6Worth §e" + money(p.price()) + " " + percent(p.d1()) + " §7(24h)"));
			else lines.add(Component.literal("§6Your price §b" + money(p.price()) + " §7(/sell " + money(sellPriceOf(id)) + ")"));
			if (stack.getCount() > 1) lines.add(Component.literal("§6Stack of " + stack.getCount()
					+ " §e" + money(p.price() * stack.getCount())));
		});

		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (screen instanceof AbstractContainerScreen<?> container) {
				ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
					drawValue(g, container);
					drawBoxPreview(g, container, mouseX, mouseY);
				});
			}
		});

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("loxmergemc", "watch"),
				(g, delta) -> { flyCamera(Minecraft.getInstance()); drawHacks(g); drawInfo(g); drawHud(g, false); drawAirJumps(g, false); drawNotices(g); });
	}

	private static void load() {
		try {
			if (Files.exists(FILE)) config = new Gson().fromJson(Files.readString(FILE), Config.class);
		} catch (Exception e) { e.printStackTrace(); }
		if (config == null) config = new Config();
		if (config.macros == null || config.macros.length != MACRO_COUNT) config.macros = new String[MACRO_COUNT];
		if (config.version < 38) { config.effects = false; config.version = 38; } // start with the clean look
	}

	// ---------- hacks ----------

	private static KeyMapping hackKey(String name, KeyMapping.Category category) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
	}

	// Freecam: the camera sits on an armor stand that only exists on your screen
	static ArmorStand camera;
	private static Vec3 camAt;
	private static float bodyYaw, bodyPitch;
	private static long camMoved;
	private static Object camWorld;
	private static final double FLY_SPEED = 12; // blocks a second, 3 times that while sprinting

	static void toggleFreecam(Minecraft client) {
		if (camera != null) { stopFreecam(client); say("§7Freecam §cOFF"); return; }
		var player = client.player;
		if (player.isPassenger()) { say("§7Get off what you are riding to use freecam."); return; }
		stopMiner(client, null);
		stopScaffold(client);
		camAt = player.getEyePosition();
		camWorld = client.level;
		bodyYaw = player.getYRot();
		bodyPitch = player.getXRot();
		camera = new ArmorStand(client.level, camAt.x, camAt.y, camAt.z);
		player.input = new ClientInput(); // your body stops listening to the movement keys
		player.xxa = 0;
		player.zza = 0;
		player.setDeltaMovement(0, player.getDeltaMovement().y, 0); // in the air you keep falling
		camMoved = System.nanoTime();
		placeCamera(client);
		client.setCameraEntity(camera);
		say(player.onGround() ? "§7Freecam §aON" : "§7Freecam §aON§7. You're in the air, so your body can still fall.");
	}

	static void stopFreecam(Minecraft client) {
		if (camera == null) return;
		camera = null;
		if (client.player == null) return;
		client.player.input = new KeyboardInput(client.options);
		client.player.setYRot(bodyYaw);
		client.player.setXRot(bodyPitch);
		client.setCameraEntity(client.player);
	}

	// Runs every frame so flying is smooth. The mouse turns your player, so the camera copies that.
	static void flyCamera(Minecraft client) {
		if (camera == null || client.player == null) return;
		long now = System.nanoTime();
		double seconds = Math.min(0.1, (now - camMoved) / 1e9);
		camMoved = now;
		var keys = client.options;
		double forward = (keys.keyUp.isDown() ? 1 : 0) - (keys.keyDown.isDown() ? 1 : 0);
		double side = (keys.keyLeft.isDown() ? 1 : 0) - (keys.keyRight.isDown() ? 1 : 0);
		double up = (keys.keyJump.isDown() ? 1 : 0) - (keys.keyShift.isDown() ? 1 : 0);
		double far = FLY_SPEED * (keys.keySprint.isDown() ? 3 : 1) * seconds;
		double yaw = Math.toRadians(client.player.getYRot());
		camAt = new Vec3(camAt.x + (-Math.sin(yaw) * forward + Math.cos(yaw) * side) * far,
				camAt.y + up * far,
				camAt.z + (Math.cos(yaw) * forward + Math.sin(yaw) * side) * far);
		placeCamera(client);
		steadyArm(client);
	}

	// The game stops updating the arm's sway while the camera isn't you, so the arm drifts. Keep it in place.
	private static void steadyArm(Minecraft client) {
		var player = client.player;
		player.xBob = player.xBobO = player.getXRot();
		player.yBob = player.yBobO = player.getYRot();
	}

	private static void placeCamera(Minecraft client) {
		camera.snapTo(camAt.x, camAt.y - camera.getEyeHeight(), camAt.z, client.player.getYRot(), client.player.getXRot());
		camera.setYHeadRot(client.player.getYRot()); // the view follows the head
		camera.yHeadRotO = client.player.getYRot();
		camera.setOldPosAndRot();
	}

	// In freecam you can place and break blocks. Clicks on anything else are thrown away.
	static void guardClicks(Minecraft client) {
		if (camera == null || client.player == null) return;
		if (client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) return;
		var keys = client.options;
		for (KeyMapping key : new KeyMapping[] {keys.keyAttack, keys.keyUse, keys.keyPickItem}) {
			while (key.consumeClick()) {}
			key.setDown(false);
		}
	}

	// Box miner: mines everything between two corners, one block at a time at normal speed, without turning your view
	private static final int MAX_BOX = 200_000;
	static BlockPos pos1, pos2;
	static boolean boxing;
	static int toMine; // blocks still to mine
	private static BlockPos aim;
	private static int aimed, counting;
	private static boolean holding, nothingNear;
	private static Object boxWorld;
	private static final Set<BlockPos> stubborn = new HashSet<>(); // would not break
	private static final Map<BlockPos, Integer> tries = new HashMap<>();

	static int nuker(String what) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return 0;
		switch (what) {
			case "pos1" -> corner(client, 1);
			case "pos2" -> corner(client, 2);
			case "start" -> startMiner(client);
			case "speed" -> nextSpeed();
			case "chests" -> toggleContainers();
			case "stop" -> stopMiner(client, "§7Box miner §cOFF");
			case "clear" -> {
				stopMiner(client, null);
				pos1 = pos2 = null;
				say("§7Box corners cleared.");
			}
			case "walk" -> {
				config.autoWalk ^= true;
				if (!config.autoWalk) stopWalk(client);
				save();
				say("§7Auto walk " + (config.autoWalk ? "§aON" : "§cOFF"));
			}
			case "all" -> {
				config.minerMode = 0;
				save();
				say("§7Box miner mines §aall blocks§7.");
			}
			case "list" -> say("§7Mining: §a" + modeName() + "§7. Whitelist: " + names(config.whitelist)
					+ ". Blacklist: " + names(config.blacklist));
			default -> say("§7/loxnuker pos1, pos2, start, stop, clear, walk, whitelist, blacklist, remove, all, list");
		}
		return 1;
	}

	static String modeName() {
		return config.minerMode == 1 ? "only the whitelist" : config.minerMode == 2 ? "all but the blacklist" : "all blocks";
	}

	private static String blockId(Block block) {
		return BuiltInRegistries.BLOCK.getKey(block).toString();
	}

	static String shortName(String id) {
		return id.replace("minecraft:", "").replace('_', ' ');
	}

	private static String names(Set<String> ids) {
		return ids.isEmpty() ? "empty" : String.join(", ", ids.stream().map(LoxMergeMCClient::shortName).toList());
	}

	// "Oak Log", "oak_log" and "minecraft:oak_log" all work
	static String findBlock(String typed) {
		String want = typed.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
		if (want.isEmpty()) return null;
		if (!want.contains(":")) want = "minecraft:" + want;
		for (Block block : BuiltInRegistries.BLOCK) if (blockId(block).equals(want)) return want;
		return null;
	}

	private static BlockPos lookedAt(Minecraft client) {
		var eyes = camera != null ? camera : client.player;
		return eyes.pick(64, 0, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
				? hit.getBlockPos() : null;
	}

	// Adds or removes a block, typed by name or the one you are looking at
	static int filter(String what, String typed) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return 0;
		String id;
		if (typed != null) id = findBlock(typed);
		else {
			BlockPos pos = lookedAt(client);
			id = pos == null ? null : blockId(client.level.getBlockState(pos).getBlock());
		}
		if (id == null) {
			say(typed == null ? "§7Look at a block, or type its name after the command." : "§7No block is called " + typed + ".");
			return 0;
		}
		if (what.equals("remove")) {
			boolean had = config.whitelist.remove(id) | config.blacklist.remove(id);
			say(had ? "§7Removed §a" + shortName(id) + " §7from your lists." : "§7" + shortName(id) + " wasn't on a list.");
		} else {
			boolean white = what.equals("whitelist");
			(white ? config.whitelist : config.blacklist).add(id);
			config.minerMode = white ? 1 : 2;
			say("§a" + shortName(id) + " §7added to the " + what + ". Mining " + modeName() + ".");
		}
		save();
		return 1;
	}

	// The corner is the block you are looking at, or your feet if you look at nothing
	static void corner(Minecraft client, int which) {
		if (boxWorld != client.level) { pos1 = pos2 = null; boxWorld = client.level; }
		stopMiner(client, "§7Box miner §cOFF");
		BlockPos pos = lookedAt(client);
		if (pos == null) pos = client.player.blockPosition();
		if (which == 1) pos1 = pos; else pos2 = pos;
		say("§7Corner " + which + " set at §a" + pos.toShortString()
				+ (pos1 == null || pos2 == null ? "" : " §7(box " + boxSize() + ")"));
	}

	private static String boxSize() {
		return (Math.abs(pos1.getX() - pos2.getX()) + 1) + " x " + (Math.abs(pos1.getY() - pos2.getY()) + 1)
				+ " x " + (Math.abs(pos1.getZ() - pos2.getZ()) + 1);
	}

	private static long volume() {
		return (Math.abs((long) pos1.getX() - pos2.getX()) + 1) * (Math.abs(pos1.getY() - pos2.getY()) + 1)
				* (Math.abs((long) pos1.getZ() - pos2.getZ()) + 1);
	}

	static void startMiner(Minecraft client) {
		if (pos1 == null || pos2 == null || boxWorld != client.level) {
			say("§7Set both corners first: /loxnuker pos1 and /loxnuker pos2");
			return;
		}
		if (volume() > MAX_BOX) { say("§7That box is too big. Keep it under " + MAX_BOX + " blocks."); return; }
		stopFreecam(client);
		stopFill("§7Fast place §cOFF");
		stubborn.clear();
		tries.clear();
		aim = null;
		counting = 0;
		toMine = countBox(client);
		if (toMine == 0) { say("§7There is nothing to mine in that box (mining " + modeName() + ")."); return; }
		stopScaffold(client);
		boxing = true;
		usedSlot = -1;
		slotBefore = client.player.getInventory().getSelectedSlot();
		noWay.clear();
		idle = 0;
		say("§7Box miner §aON§7: " + toMine + " blocks");
	}

	static void toggleMiner(Minecraft client) {
		if (boxing) stopMiner(client, "§7Box miner §cOFF");
		else startMiner(client);
	}

	static void stopMiner(Minecraft client, String message) {
		if (!boxing) return;
		boxing = false;
		aim = null;
		hold(client, false);
		stopWalk(client);
		if (slotBefore >= 0 && client.player != null) client.player.getInventory().setSelectedSlot(slotBefore);
		slotBefore = -1;
		if (message != null) say(message);
	}

	private static void hold(Minecraft client, boolean down) {
		if (down == holding) return;
		holding = down;
		client.options.keyAttack.setDown(down);
	}

	private static boolean inBox(BlockPos p) {
		return p.getX() >= Math.min(pos1.getX(), pos2.getX()) && p.getX() <= Math.max(pos1.getX(), pos2.getX())
				&& p.getY() >= Math.min(pos1.getY(), pos2.getY()) && p.getY() <= Math.max(pos1.getY(), pos2.getY())
				&& p.getZ() >= Math.min(pos1.getZ(), pos2.getZ()) && p.getZ() <= Math.max(pos1.getZ(), pos2.getZ());
	}

	// Never containers, unbreakable blocks, liquids, or anything holding lava back
	private static boolean mineable(Minecraft client, BlockPos pos) {
		var level = client.level;
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || state.getBlock() == Blocks.WATER || state.getBlock() == Blocks.LAVA) return false;
		if (level.getBlockEntity(pos) != null && !config.minerContainers || state.getDestroySpeed(level, pos) < 0) return false;
		for (BlockPos next : new BlockPos[] {pos.above(), pos.below(), pos.north(), pos.south(), pos.east(), pos.west()})
			if (level.getBlockState(next).getBlock() == Blocks.LAVA) return false;
		if (config.minerMode == 1) return config.whitelist.contains(blockId(state.getBlock()));
		return config.minerMode != 2 || !config.blacklist.contains(blockId(state.getBlock()));
	}

	private static int countBox(Minecraft client) {
		int n = 0;
		for (int x = Math.min(pos1.getX(), pos2.getX()); x <= Math.max(pos1.getX(), pos2.getX()); x++)
			for (int y = Math.min(pos1.getY(), pos2.getY()); y <= Math.max(pos1.getY(), pos2.getY()); y++)
				for (int z = Math.min(pos1.getZ(), pos2.getZ()); z <= Math.max(pos1.getZ(), pos2.getZ()); z++) {
					BlockPos pos = new BlockPos(x, y, z);
					if (!stubborn.contains(pos) && mineable(client, pos)) n++;
				}
		return n;
	}

	// Don't dig the block you stand on if it would drop you more than one block
	private static boolean holdsYouUp(Minecraft client, BlockPos pos) {
		var player = client.player;
		if (pos.getY() > Math.floor(player.getY() - 0.2)) return false;
		if (Math.abs(pos.getX() + 0.5 - player.getX()) >= 0.8 || Math.abs(pos.getZ() + 0.5 - player.getZ()) >= 0.8) return false;
		BlockState under = client.level.getBlockState(pos.below());
		return under.isAir() || under.getBlock() == Blocks.WATER || under.getBlock() == Blocks.LAVA;
	}

	private static boolean wanted(Minecraft client, BlockPos pos) {
		if (!inBox(pos) || stubborn.contains(pos)) return false;
		double reach = client.player.blockInteractionRange();
		return pos.distToCenterSqr(client.player.getEyePosition()) <= reach * reach
				&& mineable(client, pos) && !holdsYouUp(client, pos) && openSide(client, pos) != null;
	}

	private static int containersInBox(Minecraft client) {
		int n = 0;
		for (int x = Math.min(pos1.getX(), pos2.getX()); x <= Math.max(pos1.getX(), pos2.getX()); x++)
			for (int y = Math.min(pos1.getY(), pos2.getY()); y <= Math.max(pos1.getY(), pos2.getY()); y++)
				for (int z = Math.min(pos1.getZ(), pos2.getZ()); z <= Math.max(pos1.getZ(), pos2.getZ()); z++)
					if (client.level.getBlockEntity(new BlockPos(x, y, z)) != null) n++;
		return n;
	}

	private static void toggleContainers() {
		config.minerContainers ^= true;
		save();
		say("§7Box miner " + (config.minerContainers ? "§cNOW BREAKS§7 chests and hoppers. Items inside will drop."
				: "§7leaves chests and hoppers alone."));
	}

	// Highest layer first, then the closest block
	private static BlockPos nearest(Minecraft client) {
		BlockPos at = client.player.blockPosition(), best = null;
		int r = (int) Math.ceil(client.player.blockInteractionRange()) + 1;
		double closest = Double.MAX_VALUE;
		for (int y = r + 1; y >= -r && best == null; y--) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			BlockPos pos = new BlockPos(at.getX() + x, at.getY() + y, at.getZ() + z);
			if (!wanted(client, pos)) continue;
			double far = pos.distToCenterSqr(client.player.getEyePosition());
			if (far < closest) { closest = far; best = pos; }
		}
		return best;
	}

	private static void aimAt(BlockPos pos) {
		aim = pos;
		aimed = 0;
		// a block that keeps coming back is protected by the server
		if (tries.merge(pos, 1, Integer::sum) > 4) stubborn.add(pos);
	}

	private static void mineTick(Minecraft client) {
		if (client.level != boxWorld) { stopMiner(client, "§7Box miner §cOFF§7: you changed world"); return; }
		// mining carries on with your inventory or a menu open, only walking waits
		boolean menu = client.gui.screen() != null;
		if (menu) { hold(client, false); stopWalk(client); walkTo = null; }
		// checked first too, so it stops right away even with nothing else in reach
		if (usedSlot >= 0 && worn(client.player.getInventory().getItem(usedSlot))) { stopWorn(client); return; }
		if (walkTo != null) { walkTick(client); return; }
		if (holding) idle = 0;
		else if (!menu && config.autoWalk && ++idle > 5) { // nothing to mine from here for a while
			idle = 0;
			walkTo = farBlock(client);
			if (walkTo != null) { aim = null; walkTicks = 0; return; }
		}
		if (++counting >= 20) {
			counting = 0;
			toMine = countBox(client);
			if (toMine == 0) {
				int kept = config.minerContainers ? 0 : containersInBox(client);
				stopMiner(client, kept > 0 ? "§7Done, but I left " + kept + " chests, hoppers and the like. To break them: §a/loxnuker chests"
						: stubborn.isEmpty() ? "§aThe box is clear!" : "§7Done. " + stubborn.size() + " blocks would not break.");
				return;
			}
		}
		// several instant-mine blocks can go in one tick; a slower one takes the whole tick
		for (int n = 0; n < Math.max(1, Math.min(MAX_SPEED, config.minerSpeed)); n++) {
			if (aim != null && !wanted(client, aim)) { // broken, or you moved away
				if (mineable(client, aim)) tries.merge(aim, -1, Integer::sum); // still there, so that try doesn't count
				aim = null;
			}
			if (aim == null) {
				BlockPos next = nearest(client);
				nothingNear = next == null;
				if (next == null) { hold(client, false); return; }
				aimAt(next);
				if (stubborn.contains(next)) { aim = null; hold(client, false); return; }
			}
			if (++aimed > 600) { stubborn.add(aim); aim = null; hold(client, false); return; }
			pickTool(client, client.level.getBlockState(aim));
			if (worn(client.player.getMainHandItem())) { stopWorn(client); return; }
			usedSlot = client.player.getInventory().getSelectedSlot();
			if (client.level.getBlockState(aim).getDestroyProgress(client.player, client.level, aim) < 1) break;
			// instant mine: break it right now
			BlockPos now = aim;
			hold(client, false);
			client.gameMode.startDestroyBlock(now, openSide(client, now));
			client.player.swing(InteractionHand.MAIN_HAND);
			aim = null;
			idle = 0;
			if (mineable(client, now)) return; // it did not break, so don't hammer it
			if (n + 1 >= config.minerSpeed) return;
		}
		if (aim == null) return;
		noDelay(client);
		if (menu) { // the game ignores the mouse while a menu is open, so mine it directly
			client.gameMode.continueDestroyBlock(aim, openSide(client, aim));
			client.player.swing(InteractionHand.MAIN_HAND);
			idle = 0;
		} else hold(client, true);
	}

	private static final int MAX_SPEED = 5;

	private static void nextSpeed() {
		config.minerSpeed = config.minerSpeed >= MAX_SPEED ? 1 : config.minerSpeed >= 3 ? MAX_SPEED : config.minerSpeed + 1;
		save();
		say("§7Miner speed: §a" + config.minerSpeed + " blocks a tick");
	}

	private static java.lang.reflect.Field delay;

	// Normally the game waits 5 ticks after breaking a block before starting the next one
	private static void noDelay(Minecraft client) {
		try {
			if (delay == null) {
				delay = client.gameMode.getClass().getDeclaredField("destroyDelay");
				delay.setAccessible(true);
			}
			delay.setInt(client.gameMode, 0);
		} catch (ReflectiveOperationException e) {
			// then it just mines at the normal pace
		}
	}

	// The side of a block that is open to the air, or null if it is buried
	private static Direction openSide(Minecraft client, BlockPos pos) {
		for (Direction side : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN}) {
			BlockState next = client.level.getBlockState(pos.relative(side));
			if (next.canBeReplaced() || !next.canOcclude()) return side;
		}
		return null;
	}

	// ---------- box miner helpers: tools, walking, outline ----------

	private static int slotBefore = -1; // the hotbar slot to go back to
	private static BlockPos walkTo;
	private static boolean walking, jumping;
	private static int idle, walkTicks;
	private static double walkedX, walkedZ;
	private static final Set<BlockPos> noWay = new HashSet<>(); // can't be walked to in a straight line

	private static final int WORN = 10; // the miner stops when a tool has this much durability left

	private static boolean worn(ItemStack stack) {
		return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= WORN;
	}

	private static int usedSlot = -1; // the slot of the tool the miner is using

	private static void stopWorn(Minecraft client) {
		stopMiner(client, "§cBox miner stopped§7: your tool is down to " + WORN + " durability.");
	}

	// How good a hotbar item is for this block
	private static float toolScore(ItemStack stack, BlockState state) {
		float score = stack.getDestroySpeed(state);
		if (state.requiresCorrectToolForDrops() && stack.isCorrectToolForDrops(state)) score += 1000;
		return score;
	}

	private static void pickTool(Minecraft client, BlockState state) {
		Inventory inventory = client.player.getInventory();
		int best = inventory.getSelectedSlot();
		float score = toolScore(inventory.getItem(best), state);
		for (int i = 0; i < 9; i++) {
			float other = toolScore(inventory.getItem(i), state);
			if (other > score) { score = other; best = i; }
		}
		if (best != inventory.getSelectedSlot()) inventory.setSelectedSlot(best);
	}

	// The closest block left in the box that is out of reach, same height first
	private static BlockPos farBlock(Minecraft client) {
		var player = client.player;
		double reach = player.blockInteractionRange(), closest = Double.MAX_VALUE;
		BlockPos best = null;
		for (int x = Math.min(pos1.getX(), pos2.getX()); x <= Math.max(pos1.getX(), pos2.getX()); x++)
			for (int y = Math.min(pos1.getY(), pos2.getY()); y <= Math.max(pos1.getY(), pos2.getY()); y++)
				for (int z = Math.min(pos1.getZ(), pos2.getZ()); z <= Math.max(pos1.getZ(), pos2.getZ()); z++) {
					BlockPos pos = new BlockPos(x, y, z);
					double dx = x + 0.5 - player.getX(), dy = y - player.getY(), dz = z + 0.5 - player.getZ();
					double far = dx * dx + dz * dz + 4 * dy * dy;
					if (far >= closest || noWay.contains(pos) || stubborn.contains(pos) || !mineable(client, pos)
							|| openSide(client, pos) == null || pos.distToCenterSqr(player.getEyePosition()) <= reach * reach) continue;
					closest = far;
					best = pos;
				}
		return best;
	}

	// Never walk off an edge, into a deep hole or into lava
	private static boolean safeAhead(Minecraft client, double dirX, double dirZ) {
		var player = client.player;
		int feet = (int) Math.floor(player.getY() + 0.01);
		for (double side : new double[] {-0.3, 0, 0.3}) {
			int x = (int) Math.floor(player.getX() + dirX * 0.7 - dirZ * side);
			int z = (int) Math.floor(player.getZ() + dirZ * 0.7 + dirX * side);
			boolean ground = false;
			for (int y = feet; y >= feet - 2 && !ground; y--) {
				BlockState state = client.level.getBlockState(new BlockPos(x, y, z));
				if (state.getBlock() == Blocks.LAVA) return false;
				ground = !state.isAir() && state.getBlock() != Blocks.WATER;
			}
			if (!ground) return false;
		}
		return true;
	}

	private static void walkTick(Minecraft client) {
		var player = client.player;
		hold(client, false);
		if (!config.autoWalk || !mineable(client, walkTo) || wanted(client, walkTo)) { stopWalk(client); return; }
		double dx = walkTo.getX() + 0.5 - player.getX(), dz = walkTo.getZ() + 0.5 - player.getZ();
		double far = Math.sqrt(dx * dx + dz * dz);
		if (walkTicks % 30 == 0) {
			// stuck against something
			boolean stuck = walkTicks > 0 && Math.abs(player.getX() - walkedX) + Math.abs(player.getZ() - walkedZ) < 0.5;
			walkedX = player.getX();
			walkedZ = player.getZ();
			if (stuck) { noWay.add(walkTo); stopWalk(client); return; }
		}
		walkTicks++;
		if (far < 0.8) { noWay.add(walkTo); stopWalk(client); return; }
		double yaw = Math.toRadians(player.getYRot()), sin = Math.sin(yaw), cos = Math.cos(yaw);
		double forward = (-sin * dx + cos * dz) / far, left = (cos * dx + sin * dz) / far;
		int ahead = forward > 0.38 ? 1 : forward < -0.38 ? -1 : 0, across = left > 0.38 ? 1 : left < -0.38 ? -1 : 0;
		double goX = -sin * ahead + cos * across, goZ = cos * ahead + sin * across, length = Math.hypot(goX, goZ);
		if (!safeAhead(client, goX / length, goZ / length)) { noWay.add(walkTo); stopWalk(client); return; }
		walking = true;
		client.options.keyUp.setDown(ahead > 0);
		client.options.keyDown.setDown(ahead < 0);
		client.options.keyLeft.setDown(across > 0);
		client.options.keyRight.setDown(across < 0);
		boolean jump = player.horizontalCollision && player.onGround();
		if (jump || jumping) client.options.keyJump.setDown(jump);
		jumping = jump;
	}

	private static void stopWalk(Minecraft client) {
		walkTo = null;
		if (walking) for (KeyMapping key : new KeyMapping[] {client.options.keyUp, client.options.keyDown,
				client.options.keyLeft, client.options.keyRight}) key.setDown(false);
		if (jumping) client.options.keyJump.setDown(false);
		walking = jumping = false;
	}

	// A green outline around the box, visible through walls
	private static void drawBox(Minecraft client) {
		BlockPos a = pos1 != null ? pos1 : pos2, b = pos2 != null ? pos2 : pos1;
		if (a == null || boxWorld != client.level) return;
		AABB box = new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
				Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
		try (var drawing = client.collectPerTickGizmos()) {
			Gizmos.cuboid(box, GizmoStyle.strokeAndFill(0xFF55FF7F, 3f, 0x1855FF7F)).setAlwaysOnTop();
		}
	}

	// ---------- scaffold: places a block under you and breaks it after you walk off ----------

	private record Placed(net.minecraft.world.level.block.Block block, int at) {}
	static boolean scaffold;
	private static boolean toldWorn;
	private static final Map<BlockPos, Placed> trail = new LinkedHashMap<>(); // only blocks it placed
	private static BlockPos breaking;
	private static boolean sneaking;
	private static int scaffoldAge;
	private static Object scaffoldWorld;

	static void toggleScaffold(Minecraft client) {
		if (client.player == null) return;
		if (scaffold) {
			scaffold = false; // the last blocks still get cleaned up
			sneak(client, false);
			say("§7Scaffold §cOFF");
			return;
		}
		if (!equipBlocks(client)) {
			say("§7You need cobblestone, stone or another plain block in your inventory.");
			return;
		}
		stopFreecam(client);
		stopMiner(client, "§7Box miner §cOFF");
		scaffold = true;
		scaffoldWorld = client.level;
		toldWorn = false;
		floorY = Integer.MIN_VALUE;
		stopFill("§7Fast place §cOFF");
		lastX = client.player.getX();
		lastZ = client.player.getZ();
		say("§7Scaffold §aON");
	}

	// Cheap, plain blocks, best first
	private static final List<String> PLAIN = List.of("cobblestone", "stone", "cobbled_deepslate", "deepslate", "dirt",
			"netherrack", "andesite", "diorite", "granite", "tuff", "end_stone", "blackstone", "basalt", "planks");

	private static int plainRank(ItemStack stack) {
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return -1;
		String name = blockId(item.getBlock()).replace("minecraft:", "");
		return PLAIN.indexOf(name.endsWith("_planks") ? "planks" : name);
	}

	// Puts a block in your off hand, whatever is in there now (that item moves to where the blocks were)
	private static boolean equipBlocks(Minecraft client) {
		var player = client.player;
		ItemStack off = player.getOffhandItem();
		if (plainRank(off) >= 0) {
			offBlock = ((BlockItem) off.getItem()).getBlock();
			return true;
		}
		int best = -1, rank = Integer.MAX_VALUE, most = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			int r = plainRank(stack);
			if (r >= 0 && (r < rank || r == rank && stack.getCount() > most)) {
				best = i;
				rank = r;
				most = stack.getCount();
			}
		}
		if (best < 0 || player.containerMenu != player.inventoryMenu) {
			// nothing plain to swap in: use what you already chose to hold, if it is a block
			if (off.getItem() instanceof BlockItem item) {
				offBlock = item.getBlock();
				return true;
			}
			offBlock = null;
			return player.getMainHandItem().getItem() instanceof BlockItem;
		}
		offBlock = ((BlockItem) player.getInventory().getItem(best).getItem()).getBlock();
		client.gameMode.handleContainerInput(player.inventoryMenu.containerId, best < 9 ? best + 36 : best,
				OFF_HAND_BUTTON, ContainerInput.SWAP, player);
		return true;
	}

	private static int floorY; // the height the bridge is being built at
	private static double lastX, lastZ;
	private static final Set<BlockPos> coming = new HashSet<>(); // about to be walked on, never broken
	private static final int AHEAD = 4; // ticks of walking to build in advance

	// Puts floor under you and under where you are heading; true if there is nothing under you and it couldn't
	private static boolean buildFloor(Minecraft client) {
		var player = client.player;
		double x = player.getX(), z = player.getZ(), vx = x - lastX, vz = z - lastZ;
		lastX = x;
		lastZ = z;
		if (Math.abs(vx) > 1 || Math.abs(vz) > 1) vx = vz = 0; // a teleport, not walking
		boolean moving = Math.abs(vx) + Math.abs(vz) > 0.03;
		int here = (int) Math.floor(player.getY() - 0.99);
		// jumping while moving keeps the same height; jumping on the spot still builds upwards
		if (player.onGround() || !moving || here < floorY || floorY == Integer.MIN_VALUE) floorY = here;
		coming.clear();
		BlockPos under = new BlockPos((int) Math.floor(x), floorY, (int) Math.floor(z)), last = under;
		coming.add(under);
		boolean stuck = empty(client, under) && !placeAt(client, under)
				// walking diagonally: fill a corner first
				&& !(placeAt(client, new BlockPos(under.getX(), floorY, (int) Math.floor(z - vz * 3))) && placeAt(client, under))
				&& !(placeAt(client, new BlockPos((int) Math.floor(x - vx * 3), floorY, under.getZ())) && placeAt(client, under));
		if (!moving) return stuck;
		for (int i = 1; i <= AHEAD * 2; i++) {
			BlockPos next = new BlockPos((int) Math.floor(x + vx * i / 2), floorY, (int) Math.floor(z + vz * i / 2));
			if (next.equals(last)) continue;
			if (next.getX() != last.getX() && next.getZ() != last.getZ()) {
				BlockPos corner = new BlockPos(next.getX(), floorY, last.getZ());
				coming.add(corner);
				if (empty(client, corner)) placeAt(client, corner);
			}
			coming.add(next);
			if (empty(client, next)) placeAt(client, next);
			last = next;
		}
		return stuck;
	}

	// drops everything at once, without breaking any more
	private static void stopScaffold(Minecraft client) {
		scaffold = false;
		trail.clear();
		if (breaking != null) hold(client, false);
		breaking = null;
		sneak(client, false);
	}

	private static void sneak(Minecraft client, boolean down) {
		if (down == sneaking) return;
		sneaking = down;
		client.options.keyShift.setDown(down);
	}

	private static net.minecraft.world.level.block.Block offBlock; // what the off hand gets restocked with
	private static int restockedAt = -10;
	private static final int LOW = 16, OFF_HAND_BUTTON = 40;

	// Swaps a bigger stack of the same block into the off hand before it runs out
	private static void restockOffHand(Minecraft client) {
		var player = client.player;
		ItemStack off = player.getOffhandItem();
		if (offBlock == null || scaffoldAge - restockedAt < 5 || player.containerMenu != player.inventoryMenu) return;
		boolean same = off.getItem() instanceof BlockItem held && held.getBlock() == offBlock;
		if (!off.isEmpty() && (!same || off.getCount() > LOW)) return;
		int best = -1, most = off.isEmpty() ? 0 : off.getCount();
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && stack.getItem() instanceof BlockItem item && item.getBlock() == offBlock
					&& stack.getCount() > most) {
				most = stack.getCount();
				best = i;
			}
		}
		if (best < 0) return;
		restockedAt = scaffoldAge;
		// in the inventory screen's numbering the hotbar is 36 to 44
		client.gameMode.handleContainerInput(player.inventoryMenu.containerId, best < 9 ? best + 36 : best,
				OFF_HAND_BUTTON, ContainerInput.SWAP, player);
	}

	// Blocks in the off hand are used first, which leaves your main hand free for a fast tool
	private static InteractionHand blockHand(Minecraft client) {
		return client.player.getOffhandItem().getItem() instanceof BlockItem ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	private static boolean empty(Minecraft client, BlockPos pos) {
		return client.level.getBlockState(pos).canBeReplaced();
	}

	// Clicks the side of a neighbouring block so a new one appears at pos
	private static boolean placeAt(Minecraft client, BlockPos pos) {
		var player = client.player;
		InteractionHand hand = blockHand(client);
		ItemStack held = player.getItemInHand(hand);
		if (held.isEmpty() || !(held.getItem() instanceof BlockItem item)) return false;
		for (Direction side : Direction.values()) {
			BlockPos next = pos.relative(side);
			if (empty(client, next) || client.level.getBlockEntity(next) != null) continue;
			Vec3 face = new Vec3(pos.getX() + 0.5 + side.getStepX() * 0.5, pos.getY() + 0.5 + side.getStepY() * 0.5,
					pos.getZ() + 0.5 + side.getStepZ() * 0.5);
			var result = client.gameMode.useItemOn(player, hand,
					new BlockHitResult(face, side.getOpposite(), next, false));
			if (!result.consumesAction()) return false;
			player.swing(hand);
			trail.put(pos, new Placed(item.getBlock(), scaffoldAge));
			return true;
		}
		return false;
	}

	// Switches to another hotbar slot with blocks when the one in your hand runs out
	private static void moreBlocks(Minecraft client) {
		Inventory inventory = client.player.getInventory();
		if (inventory.getItem(inventory.getSelectedSlot()).getItem() instanceof BlockItem
				&& !inventory.getItem(inventory.getSelectedSlot()).isEmpty()) return;
		if (trail.isEmpty()) return;
		var last = List.copyOf(trail.values()).get(trail.size() - 1).block();
		for (int i = 0; i < 9; i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && stack.getItem() instanceof BlockItem item && item.getBlock() == last) {
				inventory.setSelectedSlot(i);
				return;
			}
		}
	}

	private static boolean holdingUp(Minecraft client, BlockPos pos) {
		var player = client.player;
		return pos.getY() >= (int) Math.floor(player.getY() - 0.2) - 1
				&& Math.abs(pos.getX() + 0.5 - player.getX()) < 0.95 && Math.abs(pos.getZ() + 0.5 - player.getZ()) < 0.95;
	}

	private static boolean inReach(Minecraft client, BlockPos pos) {
		double reach = client.player.blockInteractionRange();
		return pos.distToCenterSqr(client.player.getEyePosition()) <= reach * reach;
	}

	private static void scaffoldTick(Minecraft client) {
		var player = client.player;
		scaffoldAge++;
		if (!scaffold) coming.clear();
		if (client.level != scaffoldWorld) { stopScaffold(client); return; }
		if (client.gui.screen() != null) { if (breaking != null) hold(client, false); breaking = null; return; }
		if (scaffold) {
			restockOffHand(client);
			if (offBlock == null && blockHand(client) == InteractionHand.MAIN_HAND) moreBlocks(client);
			boolean stuck = buildFloor(client);
			// no blocks left: sneak so you can't walk off the edge
			sneak(client, stuck && player.getItemInHand(blockHand(client)).isEmpty());
		}
		// forget blocks that are already gone or were never accepted
		trail.entrySet().removeIf(e -> scaffoldAge - e.getValue().at() > 3
				&& client.level.getBlockState(e.getKey()).getBlock() != e.getValue().block());
		if (breaking != null && (!trail.containsKey(breaking) || !inReach(client, breaking) || holdingUp(client, breaking)))
			breaking = null;
		// a nearly broken tool stops the breaking, but blocks are still placed so you don't fall
		boolean wornOut = worn(player.getMainHandItem());
		if (wornOut) {
			breaking = null;
			if (!toldWorn) say("§cScaffold stopped breaking§7: your tool is down to " + WORN + " durability.");
		}
		toldWorn = wornOut;
		if (breaking == null && !wornOut) for (var e : trail.entrySet()) {
			if (scaffoldAge - e.getValue().at() > 3 && inReach(client, e.getKey()) && !holdingUp(client, e.getKey())
					&& !coming.contains(e.getKey())) {
				breaking = e.getKey();
				break;
			}
		}
		if (breaking != null) noDelay(client);
		hold(client, breaking != null);
		if (!scaffold && breaking == null) trail.clear();
		if (trail.size() > 200) trail.remove(trail.keySet().iterator().next());
	}

	static void aimScaffold(Minecraft client) {
		BlockPos target = boxing && holding ? aim : breaking;
		if (target == null || client.level == null) return;
		Direction side = openSide(client, target);
		if (side == null) side = Direction.UP;
		Vec3 face = new Vec3(target.getX() + 0.5 + side.getStepX() * 0.5, target.getY() + 0.5 + side.getStepY() * 0.5,
				target.getZ() + 0.5 + side.getStepZ() * 0.5);
		client.hitResult = new BlockHitResult(face, side, target, false);
	}

	// ---------- selling: opens /sell and shift-clicks the chosen items into it ----------

	static boolean autoSell; // off again every time you join
	private static long soldAt;
	private static int sellTries;
	private static Set<String> filling; // item ids going into the menu, null = not selling
	private static Screen sellMenu;
	private static boolean closeAfter;
	private static int fillWait, moved;
	private static final Set<Integer> clicked = new HashSet<>();

	static void setAutoSell(boolean on) {
		autoSell = on;
		sellTries = 0;
		soldAt = 0;
	}

	// "bones", "Bone Meal", "oak logs" or "bone, oak log"; null if any of them isn't an item
	static Set<String> findItems(String typed) {
		Set<String> found = new LinkedHashSet<>();
		for (String part : typed.split(",")) {
			String want = part.strip().toLowerCase(Locale.ROOT).replace(' ', '_').replace("minecraft:", "");
			if (want.isEmpty()) continue;
			String id = null;
			for (String guess : new String[] {want, want.replaceFirst("s$", ""), want.replaceFirst("es$", "")}) {
				for (var item : BuiltInRegistries.ITEM)
					if (BuiltInRegistries.ITEM.getKey(item).toString().equals("minecraft:" + guess)) id = "minecraft:" + guess;
				if (id != null) break;
			}
			if (id == null) return null;
			found.add(id);
		}
		return found.isEmpty() ? null : found;
	}

	// Renamed items are left alone, they might be special
	private static boolean sellable(ItemStack stack, Set<String> ids) {
		return !stack.isEmpty() && ids.contains(idOf(stack)) && !stack.has(DataComponents.CUSTOM_NAME);
	}

	private static int stacksOf(Minecraft client, Set<String> ids) {
		int n = 0;
		for (int i = 0; i < 36; i++) if (sellable(client.player.getInventory().getItem(i), ids)) n++;
		return n;
	}

	static boolean sellItem(String typed) {
		Minecraft client = Minecraft.getInstance();
		Set<String> ids = findItems(typed);
		if (ids == null || client.player == null) return false;
		if (stacksOf(client, ids) == 0) say("§7You have no " + names(ids) + " to sell.");
		else openSell(client, ids, false);
		return true;
	}

	private static void openSell(Minecraft client, Set<String> ids, boolean close) {
		filling = ids;
		closeAfter = close;
		sellMenu = null;
		moved = 0;
		clicked.clear();
		soldAt = System.currentTimeMillis();
		client.player.connection.sendCommand("sell");
	}

	private static void fillTick(Minecraft client) {
		Screen screen = client.gui.screen();
		if (sellMenu == null) {
			if (screen instanceof AbstractContainerScreen<?> && !(screen instanceof InventoryScreen)) {
				sellMenu = screen;
				fillWait = 6; // let the server finish setting up the menu
			} else if (System.currentTimeMillis() - soldAt > 5000) {
				filling = null;
				setAutoSell(false);
				say("§cThe /sell menu didn't open.");
			}
			return;
		}
		if (screen != sellMenu) { filling = null; return; } // you closed it
		if (--fillWait > 0) return;
		fillWait = 2; // one stack at a time, no spam
		var menu = ((AbstractContainerScreen<?>) sellMenu).getMenu();
		for (Slot slot : menu.slots) {
			if (!(slot.container instanceof Inventory) || slot.getContainerSlot() >= 36 || clicked.contains(slot.index)
					|| !sellable(slot.getItem(), filling)) continue;
			clicked.add(slot.index);
			moved++;
			client.gameMode.handleContainerInput(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE, client.player);
			return;
		}
		int stayed = stacksOf(client, filling);
		filling = null;
		if (closeAfter) client.player.closeContainer();
		else say("§7Put §a" + (moved - stayed) + " §7stacks in." + (stayed > 0 ? " " + stayed + " didn't fit." : ""));
	}

	private static boolean inventoryFull(Minecraft client) {
		for (int i = 0; i < 36; i++) if (client.player.getInventory().getItem(i).isEmpty()) return false;
		return true;
	}

	private static void sellTick(Minecraft client) {
		if (!inventoryFull(client)) { sellTries = 0; return; }
		if (client.gui.screen() != null || System.currentTimeMillis() - soldAt < 5000) return;
		Set<String> ids = findItems(config.sellItems);
		if (ids == null || stacksOf(client, ids) == 0) return;
		if (sellTries >= 3) {
			setAutoSell(false);
			say("§cAuto sell OFF§7: still full after 3 tries. Closing the menu may not sell.");
			return;
		}
		sellTries++;
		openSell(client, ids, true);
	}

	// Kick viewers: /roll, then /is a quarter of a second later
	private static final int KICK_DELAY = 5; // game ticks
	private static int kickIn;
	private static long lastKick;
	private static boolean viewersLeft = true; // the island has been empty since the last kick

	static void kickViewers(Minecraft client) {
		long now = System.currentTimeMillis();
		if (client.player == null || kickIn > 0 || now - lastKick < 2000) return;
		lastKick = now;
		stopFreecam(client);
		stopMiner(client, "§7Box miner §cOFF");
		kickIn = KICK_DELAY;
		viewersLeft = false;
		client.player.connection.sendCommand("roll");
	}

	private static void autoKick(Minecraft client) {
		boolean unwanted = unwantedViewer(System.currentTimeMillis());
		if (!unwanted) viewersLeft = true;
		long since = System.currentTimeMillis() - lastKick;
		// someone new: kick again after 2 seconds. Same viewers still there: the kick didn't work, try again after 6.
		if (config.autoKick && home && unwanted && since >= (viewersLeft ? 2000 : 6000)) {
			say(config.kickMode == 0 ? "§7Kicking " + viewerCount + " viewer(s)..."
					: "§7Kicking " + viewerNames() + "...");
			kickViewers(client);
		}
	}

	private static long unknownSince; // a viewer with no name at all

	// Is someone viewing that the kick list says should not be?
	static boolean unwantedViewer(long time) {
		boolean unknown = config.kickMode == 1 && viewerCount > open.size() && unmatched == 0;
		if (!unknown) unknownSince = 0;
		else if (unknownSince == 0) unknownSince = time;
		if (viewerCount <= 0) return false;
		if (config.kickMode == 0) return true;
		if (open.size() > viewerCount) return false; // someone is just leaving
		if (config.kickMode == 2) {
			for (Visit v : open) for (String name : v.who) if (listed(config.banned, name)) return true;
			return false;
		}
		// whitelist: everyone it could be has to be a friend
		for (Visit v : open) {
			if (v.who.isEmpty()) return true;
			for (String name : v.who) if (!listed(config.friends, name)) return true;
		}
		return unknown && time - unknownSince >= 2000;
	}

	private static boolean listed(Set<String> list, String name) {
		return list.stream().anyMatch(name::equalsIgnoreCase);
	}

	private static String viewerNames() {
		Set<String> names = new LinkedHashSet<>();
		for (Visit v : open) names.add(v.name);
		return names.isEmpty() ? "an unknown viewer" : String.join(", ", names);
	}

	// Puts a name on the whitelist (1) or blacklist (2). A name is only ever on one of them.
	static void addKickName(int mode, String typed) {
		String name = typed.trim();
		if (!name.matches("[A-Za-z0-9_.]{2,20}")) { say("§7Type a player's name, with no spaces."); return; }
		removeKickName(name);
		(mode == 1 ? config.friends : config.banned).add(name);
		config.kickMode = mode;
		config.autoKick = true;
		save();
		say("§a" + name + " §7added to the " + (mode == 1 ? "whitelist" : "blacklist") + ". Auto kick is §aON");
	}

	static boolean removeKickName(String name) {
		boolean had = config.friends.removeIf(name::equalsIgnoreCase) | config.banned.removeIf(name::equalsIgnoreCase);
		save();
		return had;
	}

	private static void kickMode(int mode) {
		config.kickMode = mode;
		if (mode != 0) config.autoKick = true;
		save();
	}

	static int kickCommand(String what, String name) {
		if (what.equals("whitelist") || what.equals("blacklist")) {
			int mode = what.equals("whitelist") ? 1 : 2;
			if (name != null) addKickName(mode, name);
			else {
				kickMode(mode);
				say("§7Auto kick now uses the §a" + what + " §7and is §aON");
			}
		} else if (what.equals("everyone")) {
			kickMode(0);
			say("§7Auto kick now kicks §aeveryone");
		} else if (what.equals("remove") && name != null) {
			say(removeKickName(name.trim()) ? "§7Removed §a" + name.trim() : "§7" + name.trim() + " wasn't on a list.");
		} else {
			say("§7Auto kick " + (config.autoKick ? "§aON" : "§cOFF") + "§7: "
					+ new String[] {"everyone", "whitelist", "blacklist"}[config.kickMode]);
			say("§7Whitelist: §a" + (config.friends.isEmpty() ? "empty" : String.join(", ", config.friends)));
			say("§7Blacklist: §c" + (config.banned.isEmpty() ? "empty" : String.join(", ", config.banned)));
		}
		return 1;
	}

	private static void hackTick(Minecraft client) {
		if (kickIn > 0 && --kickIn == 0) client.player.connection.sendCommand("is");
		if (camera != null) {
			// back to your body if you die or change world
			if (!client.player.isAlive() || client.level != camWorld) { stopFreecam(client); say("§7Freecam §cOFF"); }
			else flyCamera(client);
		}
		if (boxing) {
			if (client.player.hurtTime > 0) stopMiner(client, "§7Box miner §cOFF§7: you got hurt");
			else mineTick(client);
		}
		drawBox(client);
		drawLooked(client);
		if (scaffold || !trail.isEmpty()) scaffoldTick(client);
		if (filling != null) fillTick(client);
		else if (autoSell) sellTick(client);
	}

	// when you leave the server
	private static void forgetHacks(Minecraft client) {
		camera = null;
		kickIn = 0;
		if (boxing) { boxing = false; hold(client, false); stopWalk(client); slotBefore = -1; }
		pos1 = pos2 = null;
		stopScaffold(client);
		setAutoSell(false);
		filling = null;
		boxFilling = false;
		fill1 = fill2 = null;
	}

	// The game also hides the outline on the block you look at in freecam
	private static void drawLooked(Minecraft client) {
		if (camera == null || client.gui.screen() != null) return;
		if (!(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
		BlockPos pos = hit.getBlockPos();
		var shape = client.level.getBlockState(pos).getShape(client.level, pos);
		if (shape.isEmpty()) return;
		try (var drawing = client.collectPerTickGizmos()) {
			Gizmos.cuboid(shape.bounds().move(pos).inflate(0.002), GizmoStyle.strokeAndFill(0xB0000000, 2.5f, 0));
		}
	}

	// The game hides your hotbar in freecam, so it is drawn here
	private static void drawHotbar(GuiGraphicsExtractor g, Minecraft client) {
		if (client.gui.screen() != null) return;
		var player = client.player;
		Inventory inventory = player.getInventory();
		int left = client.getWindow().getGuiScaledWidth() / 2 - 91, top = client.getWindow().getGuiScaledHeight() - 22;
		g.fill(left, top, left + 182, top + 22, 0xC00C2416);
		for (int i = 0; i < 9; i++) slotBox(g, client, left + 1 + i * 20, top + 1, inventory.getItem(i), i == inventory.getSelectedSlot());
		ItemStack off = player.getOffhandItem();
		if (!off.isEmpty()) {
			g.fill(left - 29, top, left - 7, top + 22, 0xC00C2416);
			slotBox(g, client, left - 28, top + 1, off, false);
		}
	}

	private static void slotBox(GuiGraphicsExtractor g, Minecraft client, int x, int y, ItemStack stack, boolean picked) {
		if (picked) g.fill(x, y, x + 20, y + 20, 0xFFFFF1D0);
		g.fill(x + 1, y + 1, x + 19, y + 19, picked ? 0xFF1F4A30 : 0x40FFF1D0);
		if (stack.isEmpty()) return;
		g.item(stack, x + 2, y + 2);
		g.itemDecorations(client.font, stack, x + 2, y + 2);
	}

	private static void drawHacks(GuiGraphicsExtractor g) {
		if (camera == null && !boxing && !autoSell && !scaffold) return;
		Minecraft client = Minecraft.getInstance();
		List<String> on = new ArrayList<>();
		if (camera != null) {
			on.add("§a§lFREECAM");
			drawHotbar(g, client);
		}
		if (boxing) on.add("§a§lBOX MINER §r" + toMine + " left" + (nothingNear ? " §e- walk closer" : ""));
		if (autoSell) on.add("§a§lAUTO SELL");
		if (scaffold) on.add("§a§lSCAFFOLD §r" + client.player.getItemInHand(blockHand(client)).getCount() + " blocks" + (toldWorn ? " §c- tool low, not breaking" : ""));
		String text = String.join("  §7|  ", on);
		g.text(client.font, text, (client.getWindow().getGuiScaledWidth() - client.font.width(text)) / 2, 6, CREAM);
	}

	// ---------- info HUD, chunk borders, light spots, shulker preview ----------

	static List<String> infoLines(Minecraft client) {
		var who = camera != null ? camera : client.player; // in freecam it describes the camera
		BlockPos at = who.blockPosition();
		List<String> lines = new ArrayList<>();
		if (config.hudCoords) lines.add("§aXYZ §r" + at.getX() + " / " + at.getY() + " / " + at.getZ());
		if (config.hudChunk) lines.add("§aChunk §r" + (at.getX() >> 4) + ", " + (at.getZ() >> 4)
				+ " §7(" + (at.getX() & 15) + ", " + (at.getZ() & 15) + " inside)");
		if (config.hudFacing) {
			String way = who.getDirection().getName();
			String axis = way.equals("north") ? "-Z" : way.equals("south") ? "+Z" : way.equals("west") ? "-X" : "+X";
			lines.add("§aFacing §r" + way + " §7(" + axis + ")");
		}
		if (config.hudBiome) lines.add("§aBiome §r" + shortName(client.level.getBiome(at).getRegisteredName()));
		if (config.hudLight) lines.add("§aLight §r" + client.level.getBrightness(LightLayer.BLOCK, at));
		if (config.hudFps) lines.add("§aFPS §r" + client.getFps());
		return lines;
	}

	private static void drawInfo(GuiGraphicsExtractor g) {
		Minecraft client = Minecraft.getInstance();
		if (!config.infoHud || client.player == null || client.level == null) return;
		List<String> lines = infoLines(client);
		if (lines.isEmpty()) return;
		int width = 0;
		for (String line : lines) width = Math.max(width, client.font.width(line));
		int w = width + 8, h = lines.size() * 10 + 5;
		int x = config.hudCorner % 2 == 0 ? 3 : client.getWindow().getGuiScaledWidth() - w - 3;
		int y = config.hudCorner < 2 ? 18 : client.getWindow().getGuiScaledHeight() - h - 48;
		int[] farm = farmBox(client);
		if (farm != null && x < farm[2] && x + w > farm[0] && y < farm[3] && y + h > farm[1]) {
			y = config.hudCorner < 2 ? farm[3] + 3 : farm[1] - h - 3;
		}
		g.fill(x, y, x + w, y + h, 0xA00C2416);
		for (int i = 0; i < lines.size(); i++) g.text(client.font, lines.get(i), x + 4, y + 4 + i * 10, CREAM);
	}

	// left, top, right, bottom of the Farm Watch box, or null when it is not showing
	private static int[] farmBox(Minecraft client) {
		List<String> watchers = spectatorLines();
		boolean session = config.sessionHud && balance >= 0;
		if (!config.hudOn || config.hud.isEmpty() && !session && watchers.isEmpty()) return null;
		int bottom = 16 + config.hud.size() * 18 + (session ? 13 : 0) + (watchers.isEmpty() ? 0 : watchers.size() * 10 + 4);
		float scale = config.size / 100f;
		return new int[] {config.x, config.y, config.x + Math.round(170 * scale), config.y + Math.round(bottom * scale)};
	}

	private static final List<BlockPos> darkSpots = new ArrayList<>();
	private static int overlayAge;

	// Lines drawn in the world, refreshed every tick
	static void overlays(Minecraft client) {
		if (client.level == null || (!config.chunkBorders && !config.lightSpots)) return;
		if (config.lightSpots && overlayAge++ % 10 == 0) findDarkSpots(client);
		try (var drawing = client.collectPerTickGizmos()) {
			if (config.chunkBorders) chunkBorders(client);
			if (config.lightSpots) for (BlockPos p : darkSpots) {
				double x = p.getX(), y = p.getY() + 0.02, z = p.getZ();
				Gizmos.line(new Vec3(x + 0.2, y, z + 0.2), new Vec3(x + 0.8, y, z + 0.8), 0xFFFF5555, 2f);
				Gizmos.line(new Vec3(x + 0.8, y, z + 0.2), new Vec3(x + 0.2, y, z + 0.8), 0xFFFF5555, 2f);
			}
		}
	}

	private static void chunkBorders(Minecraft client) {
		BlockPos at = (camera != null ? camera : client.player).blockPosition();
		int x0 = at.getX() >> 4 << 4, z0 = at.getZ() >> 4 << 4;
		double low = at.getY() - 16, high = at.getY() + 24;
		for (int i = 0; i <= 16; i += 4) {
			int color = i % 16 == 0 ? 0xFFFFF1D0 : 0xA055FF7F; // cream corners, green in between
			for (double[] p : new double[][] {{x0 + i, z0}, {x0 + i, z0 + 16}, {x0, z0 + i}, {x0 + 16, z0 + i}})
				Gizmos.line(new Vec3(p[0], low, p[1]), new Vec3(p[0], high, p[1]), color, i % 16 == 0 ? 3f : 1.5f);
		}
		// flat rings at your feet and at the 16-block heights above and below
		int section = at.getY() >> 4 << 4;
		for (double y : new double[] {section, at.getY(), section + 16}) {
			Vec3 a = new Vec3(x0, y, z0), b = new Vec3(x0 + 16, y, z0), c = new Vec3(x0 + 16, y, z0 + 16), d = new Vec3(x0, y, z0 + 16);
			Gizmos.line(a, b, 0xFF55FF7F, 2f);
			Gizmos.line(b, c, 0xFF55FF7F, 2f);
			Gizmos.line(c, d, 0xFF55FF7F, 2f);
			Gizmos.line(d, a, 0xFF55FF7F, 2f);
		}
	}

	// Floors with no block light, where monsters can spawn
	private static void findDarkSpots(Minecraft client) {
		darkSpots.clear();
		BlockPos at = client.player.blockPosition();
		for (int x = -8; x <= 8; x++) for (int y = -4; y <= 2; y++) for (int z = -8; z <= 8; z++) {
			BlockPos pos = new BlockPos(at.getX() + x, at.getY() + y, at.getZ() + z);
			if (client.level.getBlockState(pos).isAir() && client.level.getBlockState(pos.below()).canOcclude()
					&& client.level.getBrightness(LightLayer.BLOCK, pos) == 0) darkSpots.add(pos);
		}
	}

	private static java.lang.reflect.Field hovered;

	// The game keeps "which slot is the mouse on" private, so it is read this way
	private static Slot hoveredSlot(AbstractContainerScreen<?> screen) {
		try {
			if (hovered == null) {
				hovered = AbstractContainerScreen.class.getDeclaredField("hoveredSlot");
				hovered.setAccessible(true);
			}
			return (Slot) hovered.get(screen);
		} catch (ReflectiveOperationException e) {
			return null;
		}
	}

	// A picture of what is inside the shulker box you point at
	static void drawBoxPreview(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen, int mouseX, int mouseY) {
		if (!config.boxPreview) return;
		Slot slot = hoveredSlot(screen);
		if (slot == null || slot.getItem().isEmpty()) return;
		ItemContainerContents contents = slot.getItem().get(DataComponents.CONTAINER);
		if (contents == null) return;
		NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY); // a shulker box has 27 slots
		contents.copyInto(items);
		if (items.stream().allMatch(ItemStack::isEmpty)) return;
		Minecraft client = Minecraft.getInstance();
		int rows = Math.max(3, (items.size() + 8) / 9), w = 9 * 18 + 8, h = rows * 18 + 8;
		// left of the mouse so the normal tooltip doesn't cover it
		int x = mouseX - w - 8, y = mouseY - 12;
		if (x < 2) { x = 2; y = mouseY - h - 16; }
		if (y < 2) y = x == 2 ? mouseY + 40 : 2;
		y = Math.min(y, client.getWindow().getGuiScaledHeight() - h - 2);
		g.nextStratum(); // above the items already on screen
		g.fill(x, y, x + w, y + h, 0xF00C2416);
		g.fill(x, y, x + w, y + 1, 0xFF55FF7F);
		g.fill(x, y + h - 1, x + w, y + h, 0xFF55FF7F);
		for (int i = 0; i < rows * 9; i++) {
			int cx = x + 4 + i % 9 * 18, cy = y + 4 + i / 9 * 18;
			g.fill(cx, cy, cx + 17, cy + 17, 0x30FFF1D0);
			if (i >= items.size() || items.get(i).isEmpty()) continue;
			g.item(items.get(i), cx, cy);
			g.itemDecorations(client.font, items.get(i), cx, cy);
		}
	}

	// ---------- fast XP repair ----------

	private static final int BOTTLES_A_TICK = 2, SETTLE = 40; // 40 ticks = 2 seconds with no change
	private static int xpBudget, xpQuiet, xpLast, xpFails, xpSlot = -1;
	private static boolean xpHealed; // did this round repair anything

	static int toggleXp() {
		config.fastXp ^= true;
		save();
		say("§7Fast XP repair " + (config.fastXp ? "§aON" : "§cOFF"));
		return 1;
	}

	private static boolean isBottle(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("minecraft:experience_bottle");
	}

	// Throws bottles straight down until the tool is fixed, without moving your view
	static void xpTick(Minecraft client) {
		var player = client.player;
		ItemStack tool = player.getMainHandItem(), off = player.getOffhandItem();
		int slot = player.getInventory().getSelectedSlot();
		if (!config.fastXp || !isBottle(off) || !tool.isDamageableItem() || tool.getDamageValue() <= 0) {
			xpSlot = -1; // start fresh next time
			return;
		}
		int damage = tool.getDamageValue();
		if (slot != xpSlot) {
			xpSlot = slot;
			xpFails = 0;
			newRound(damage);
		}
		if (xpFails >= 3) return; // gave up on this tool
		// only a repair counts as news, so mining with the tool at the same time is fine
		if (damage < xpLast) { xpHealed = true; xpQuiet = 0; }
		xpLast = damage;
		if (xpBudget > 0) {
			restockBottles(client, off);
			float pitch = player.getXRot();
			player.setXRot(90);
			for (int i = 0; i < BOTTLES_A_TICK && xpBudget > 0 && isBottle(player.getOffhandItem()); i++, xpBudget--)
				client.gameMode.useItem(player, InteractionHand.OFF_HAND);
			player.setXRot(pitch);
		} else if (++xpQuiet >= SETTLE) { // the orbs have all arrived: still damaged?
			xpFails = xpHealed ? 0 : xpFails + 1;
			if (xpFails >= 3) say("§cFast XP stopped§7: the tool isn't repairing. Does it have Mending?");
			else newRound(damage);
		}
	}

	// one bottle is about 14 durability, so only throw about as many as are needed
	private static void newRound(int damage) {
		xpBudget = damage / 14 + 3;
		xpLast = damage;
		xpHealed = false;
		xpQuiet = 0;
	}

	private static void restockBottles(Minecraft client, ItemStack off) {
		var player = client.player;
		if (off.getCount() > 4 || player.containerMenu != player.inventoryMenu) return;
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (isBottle(stack) && stack.getCount() > off.getCount()) {
				client.gameMode.handleContainerInput(player.inventoryMenu.containerId, i < 9 ? i + 36 : i,
						OFF_HAND_BUTTON, ContainerInput.SWAP, player);
				return;
			}
		}
	}

	// ---------- fast place: fills a box with blocks from your whitelist ----------

	private static BlockPos fill1, fill2;
	private static Object fillWorld;
	private static boolean boxFilling;
	private static int fillLeft, fillCount;
	private static final Map<BlockPos, Integer> fillTries = new HashMap<>();

	static int placeCommand(String what) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return 0;
		switch (what) {
			case "pos1" -> fillCorner(client, 1);
			case "pos2" -> fillCorner(client, 2);
			case "start" -> startFill(client);
			case "stop" -> stopFill("§7Fast place §cOFF");
			case "clear" -> {
				stopFill(null);
				fill1 = fill2 = null;
				say("§7Fast place corners cleared.");
			}
			case "speed" -> nextPlaceSpeed();
			case "list" -> say("§7Fast place may use: §a" + (config.placeList.isEmpty() ? "nothing yet"
					: String.join(", ", config.placeList.stream().map(LoxMergeMCClient::shortName).toList())));
			default -> toggleFill(client);
		}
		return 1;
	}

	static void toggleFill(Minecraft client) {
		if (boxFilling) stopFill("§7Fast place §cOFF");
		else startFill(client);
	}

	// add = false removes. With no name typed it uses the block you hold, or the one you look at.
	static int fillList(boolean add, String typed) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return 0;
		String id = null;
		if (typed != null) id = findBlock(typed);
		else if (client.player.getMainHandItem().getItem() instanceof BlockItem item) id = blockId(item.getBlock());
		else {
			BlockPos pos = lookedAt(client);
			if (pos != null) id = blockId(client.level.getBlockState(pos).getBlock());
		}
		if (id == null) {
			say(typed == null ? "§7Hold a block, or type its name after the command." : "§7No block is called " + typed + ".");
			return 0;
		}
		if (add) {
			config.placeList.add(id);
			say("§a" + shortName(id) + " §7added. Fast place only uses your whitelist.");
		} else say(config.placeList.remove(id) ? "§7Removed §a" + shortName(id) : "§7" + shortName(id) + " wasn't on the list.");
		save();
		return 1;
	}

	static void fillCorner(Minecraft client, int which) {
		if (fillWorld != client.level) { fill1 = fill2 = null; fillWorld = client.level; }
		stopFill("§7Fast place §cOFF");
		BlockPos pos = lookedAt(client);
		if (pos == null) pos = client.player.blockPosition();
		if (which == 1) fill1 = pos; else fill2 = pos;
		say("§7Place corner " + which + " set at §a" + pos.toShortString()
				+ (fill1 == null || fill2 == null ? "" : " §7(box " + fillSize() + ")"));
	}

	private static long fillVolume() {
		return (long) (Math.abs(fill1.getX() - fill2.getX()) + 1) * (Math.abs(fill1.getY() - fill2.getY()) + 1)
				* (Math.abs(fill1.getZ() - fill2.getZ()) + 1);
	}

	private static String fillSize() {
		return (Math.abs(fill1.getX() - fill2.getX()) + 1) + "x" + (Math.abs(fill1.getY() - fill2.getY()) + 1)
				+ "x" + (Math.abs(fill1.getZ() - fill2.getZ()) + 1);
	}

	static void startFill(Minecraft client) {
		if (fill1 == null || fill2 == null || fillWorld != client.level) {
			say("§7Set both corners first: /loxplace pos1 and /loxplace pos2");
			return;
		}
		if (fillVolume() > MAX_BOX) { say("§7That box is too big. Keep it under " + MAX_BOX + " blocks."); return; }
		if (config.placeList.isEmpty()) { say("§7Pick a block first: hold it and type /loxplace whitelist"); return; }
		if (!equipListed(client)) { say("§7You have none of your whitelisted blocks."); return; }
		fillLeft = countEmpty(client);
		if (fillLeft == 0) { say("§7That box is already full."); return; }
		stopMiner(client, "§7Box miner §cOFF");
		stopScaffold(client);
		fillTries.clear();
		unchecked.clear();
		checked.clear();
		checkStep = checkRounds = stillTicks = 0;
		fillCount = 0;
		boxFilling = true;
		say("§7Fast place §aON§7: " + fillLeft + " spaces to fill");
	}

	private static void stopFill(String message) {
		if (!boxFilling) return;
		boxFilling = false;
		if (message != null) say(message);
	}

	private static boolean listed(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof BlockItem item && config.placeList.contains(blockId(item.getBlock()));
	}

	// Keeps a whitelisted block in your off hand, so your main hand is free
	private static boolean equipListed(Minecraft client) {
		var player = client.player;
		ItemStack off = player.getOffhandItem();
		boolean ready = listed(off);
		if (ready && off.getCount() > 16 || player.containerMenu != player.inventoryMenu) return ready;
		int best = -1, most = ready ? off.getCount() : 0;
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (listed(stack) && stack.getCount() > most) { best = i; most = stack.getCount(); }
		}
		if (best < 0) return ready;
		client.gameMode.handleContainerInput(player.inventoryMenu.containerId, best < 9 ? best + 36 : best,
				OFF_HAND_BUTTON, ContainerInput.SWAP, player);
		return true;
	}

	private static List<BlockPos> fillBox() {
		List<BlockPos> all = new ArrayList<>();
		for (int y = Math.min(fill1.getY(), fill2.getY()); y <= Math.max(fill1.getY(), fill2.getY()); y++)
			for (int x = Math.min(fill1.getX(), fill2.getX()); x <= Math.max(fill1.getX(), fill2.getX()); x++)
				for (int z = Math.min(fill1.getZ(), fill2.getZ()); z <= Math.max(fill1.getZ(), fill2.getZ()); z++)
					all.add(new BlockPos(x, y, z));
		return all;
	}

	private static int countEmpty(Minecraft client) {
		int n = 0;
		for (BlockPos pos : fillBox()) if (empty(client, pos)) n++;
		return n;
	}

	// you can't place a block where you are standing
	private static boolean inYou(Minecraft client, BlockPos pos) {
		var player = client.player;
		return Math.abs(pos.getX() + 0.5 - player.getX()) < 0.8 && Math.abs(pos.getZ() + 0.5 - player.getZ()) < 0.8
				&& pos.getY() + 1 > player.getY() && pos.getY() < player.getY() + 1.8;
	}

	// Empty spaces you can reach: lowest layer first, the far ones before the near ones
	private static List<BlockPos> fillable(Minecraft client) {
		var eyes = client.player.getEyePosition();
		double reach = client.player.blockInteractionRange();
		int r = (int) Math.ceil(reach) + 1;
		BlockPos at = client.player.blockPosition();
		List<BlockPos> found = new ArrayList<>();
		for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
			BlockPos pos = new BlockPos(at.getX() + x, at.getY() + y, at.getZ() + z);
			if (between(pos.getX(), fill1.getX(), fill2.getX()) && between(pos.getY(), fill1.getY(), fill2.getY())
					&& between(pos.getZ(), fill1.getZ(), fill2.getZ()) && pos.distToCenterSqr(eyes) <= reach * reach
					&& empty(client, pos) && !inYou(client, pos) && fillTries.getOrDefault(pos, 0) < 4) found.add(pos);
		}
		found.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(p -> -p.distToCenterSqr(eyes)));
		return found;
	}

	private static boolean between(int v, int a, int b) { return v >= Math.min(a, b) && v <= Math.max(a, b); }

	private static void placeTick(Minecraft client) {
		drawFillBox(client);
		if (!boxFilling) return;
		if (client.level != fillWorld) { stopFill("§7Fast place §cOFF§7: you changed world"); return; }
		if (checkStep > 0) { checkTick(client); return; }
		if (++fillCount >= 20) {
			fillCount = 0;
			fillLeft = countEmpty(client);
			if (fillLeft == 0) { startCheck("§7Box looks full. Checking it with the server..."); return; }
		}
		if (!equipListed(client)) {
			if (unchecked.isEmpty()) stopFill("§7Fast place §cOFF§7: out of whitelisted blocks");
			else startCheck("§7Out of blocks. Checking what was placed...");
			return;
		}
		int placed = 0;
		for (BlockPos pos : fillable(client)) {
			if (placed >= Math.max(1, Math.min(MAX_SPEED, config.placeSpeed)) || !listed(client.player.getOffhandItem())) break;
			if (!placeAt(client, pos)) continue; // nothing to place it against yet
			trail.remove(pos); // these stay, unlike scaffold blocks
			unchecked.add(pos);
			fillTries.merge(pos, 1, Integer::sum); // a space that empties again 4 times is left alone
			placed++;
		}
		// nothing left that can be placed from here (the box can't count the space you stand in): check now
		stillTicks = placed > 0 ? 0 : stillTicks + 1;
		if (stillTicks >= 20 && !unchecked.isEmpty()) startCheck("§7Checking the placed blocks with the server...");
	}

	// ----- double check: your game can show a block the server never accepted (a ghost block) -----

	private static final Set<BlockPos> unchecked = new LinkedHashSet<>(); // placed, not yet confirmed
	private static int checkStep, checkWait, checkRounds, stillTicks; // step 0 placing, 1 settling, 2 asking, 3 waiting for answers
	private static final List<BlockPos> checked = new ArrayList<>(); // asked about in this check
	private static final int CHECK_WAIT = 40; // 2 seconds, plenty for a slow connection

	private static void startCheck(String message) {
		checkStep = 1;
		checkWait = 0;
		say(message);
	}

	// a hotbar slot that can't place or change anything when you right click with it
	private static int safeSlot(Minecraft client) {
		Inventory inventory = client.player.getInventory();
		for (int i = 0; i < 9; i++) if (inventory.getItem(i).isEmpty()) return i;
		for (int i = 0; i < 9; i++) {
			String name = BuiltInRegistries.ITEM.getKey(inventory.getItem(i).getItem()).toString();
			if (name.endsWith("_pickaxe") || name.endsWith("_sword")) return i;
		}
		return -1;
	}

	private static void checkTick(Minecraft client) {
		if (checkStep == 1) {
			if (++checkWait >= CHECK_WAIT) checkStep = 2;
		} else if (checkStep == 2) {
			askServer(client);
		} else if (++checkWait >= CHECK_WAIT) {
			int ghosts = 0;
			for (BlockPos pos : checked) if (empty(client, pos)) { ghosts++; fillTries.remove(pos); }
			checked.clear();
			fillLeft = countEmpty(client);
			if (fillLeft == 0) { stopFill("§aThe box is filled and checked!"); return; }
			if (!equipListed(client)) { stopFill("§7Fast place §cOFF§7: out of blocks, " + fillLeft + " spaces still empty"); return; }
			if (ghosts > 0 && ++checkRounds > 5) { stopFill("§cFast place stopped§7: the server keeps refusing " + ghosts + " blocks"); return; }
			say(ghosts > 0 ? "§7" + ghosts + " ghost blocks found, placing them again"
					: "§7Checked, they're all real. " + fillLeft + " spaces left: under you or out of reach");
			fillCount = stillTicks = 0;
			checkStep = 0;
		}
	}

	// Right clicking a block makes the server send back what is really there
	private static void askServer(Minecraft client) {
		var player = client.player;
		int slot = safeSlot(client);
		if (slot < 0) {
			stopFill("§cCan't double check§7: keep an empty hotbar slot or a pickaxe in your hotbar");
			return;
		}
		Inventory inventory = player.getInventory();
		int before = inventory.getSelectedSlot(), asked = 0;
		double reach = player.blockInteractionRange();
		for (var it = unchecked.iterator(); it.hasNext() && asked < config.placeSpeed; ) {
			BlockPos pos = it.next();
			if (pos.distToCenterSqr(player.getEyePosition()) > reach * reach) continue;
			it.remove();
			checked.add(pos);
			if (empty(client, pos) || client.level.getBlockEntity(pos) != null) continue; // already known, or would open
			inventory.setSelectedSlot(slot);
			client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(
					new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5), Direction.UP, pos, false));
			asked++;
		}
		inventory.setSelectedSlot(before);
		if (unchecked.isEmpty()) {
			checkStep = 3;
			checkWait = 0;
		} else if (asked == 0 && ++checkWait % 60 == 0) say("§7Walk closer: " + unchecked.size() + " blocks left to check");
	}

	private static void drawFillBox(Minecraft client) {
		BlockPos a = fill1 != null ? fill1 : fill2, b = fill2 != null ? fill2 : fill1;
		if (a == null || fillWorld != client.level) return;
		AABB box = new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
				Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
		try (var drawing = client.collectPerTickGizmos()) {
			Gizmos.cuboid(box, GizmoStyle.strokeAndFill(0xFFFFF1D0, 3f, 0x18FFF1D0)).setAlwaysOnTop();
		}
	}

	private static void nextPlaceSpeed() {
		config.placeSpeed = config.placeSpeed >= MAX_SPEED ? 1 : config.placeSpeed >= 3 ? MAX_SPEED : config.placeSpeed + 1;
		save();
		say("§7Place speed: §a" + config.placeSpeed + " blocks a tick");
	}

	// ---------- auto reconnect ----------

	private static final int[] RETRY_AFTER = {5, 10, 20, 30, 60}; // seconds, then every 60
	private static final int RETRIES = 30; // long enough to sit out a server restart
	private static ServerData lastServer;
	private static Object countedScreen;
	private static long reconnectAt;
	private static int reconnectTries, islandWait, islandSends, stableTicks;
	private static boolean rejoining;

	static int toggleReconnect() {
		config.autoReconnect ^= true;
		save();
		say("§7Auto reconnect " + (config.autoReconnect ? "§aON" : "§cOFF"));
		return 1;
	}

	private static String reconnectText() {
		if (!config.autoReconnect || reconnectAt == 0) return null;
		long left = Math.max(0, (reconnectAt - System.currentTimeMillis() + 999) / 1000);
		return "§aReconnecting in " + left + "s §7(go back to the server list to cancel)";
	}

	static void reconnectTick(Minecraft client) {
		var screen = client.gui.screen();
		if (client.player == null) {
			islandWait = stableTicks = 0;
			// you left on purpose
			if (screen instanceof TitleScreen || screen instanceof JoinMultiplayerScreen) {
				rejoining = false;
				reconnectAt = 0;
				reconnectTries = 0;
				lastServer = null;
				return;
			}
			if (!config.autoReconnect || lastServer == null || !(screen instanceof DisconnectedScreen)) return;
			long now = System.currentTimeMillis();
			if (screen != countedScreen) { // just disconnected, or the last try failed
				countedScreen = screen;
				reconnectAt = reconnectTries >= RETRIES ? 0
						: now + RETRY_AFTER[Math.min(reconnectTries, RETRY_AFTER.length - 1)] * 1000L;
			}
			if (reconnectAt != 0 && now >= reconnectAt) {
				reconnectAt = 0;
				reconnectTries++;
				rejoining = true;
				ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), client,
						ServerAddress.parseString(lastServer.ip), lastServer, false, null);
			}
			return;
		}
		ServerData server = client.getCurrentServer();
		if (server != null) lastServer = server;
		reconnectAt = 0;
		if (rejoining) { // you land in the hub: give it 5 seconds, then go to your island
			rejoining = false;
			islandWait = 100;
			islandSends = 0;
		}
		if (++stableTicks == 1200) reconnectTries = 0;
		if (islandWait > 0 && --islandWait == 0) {
			if (islandSends > 0 && onMyIsland(sidebar(client))) return;
			if (islandSends >= 3) return;
			client.player.connection.sendCommand("is");
			islandSends++;
			islandWait = 200; // check again in 10 seconds
		}
	}

	private static boolean onMyIsland(List<String> lines) {
		return lines != null && lines.stream().map(line -> line.trim().toLowerCase(Locale.ROOT))
				.anyMatch(line -> line.startsWith("island") && line.contains("your"));
	}

	// ---------- macros ----------

	private static final int MACRO_COUNT = 8;
	private static final KeyMapping[] macroKeys = new KeyMapping[MACRO_COUNT];
	private static final long[] macroUsed = new long[MACRO_COUNT];

	// Always exactly one slash: "home mob", "/home mob" and "//home mob" all become "/home mob"
	static String oneSlash(String text) {
		String command = text == null ? "" : text.strip().replaceFirst("^[/\\s]+", "");
		return command.isEmpty() ? "" : "/" + command;
	}

	private static void runMacro(Minecraft client, int i) {
		String command = oneSlash(config.macros[i]);
		long now = System.currentTimeMillis();
		if (command.isEmpty() || client.player == null || now - macroUsed[i] < 500) return;
		macroUsed[i] = now;
		client.player.connection.sendCommand(command.substring(1));
	}

	// ---------- trees ----------

	// Averages from simulating thousands of trees with Minecraft's growing rules
	record Tree(String name, String wood, double logs, double leaves, double saplingChance, boolean apples, int saplings) {
		boolean nether() { return wood.equals("crimson") || wood.equals("warped"); }
		String log() { return "minecraft:" + wood + (nether() ? "_stem" : "_log"); }
		String leaf() { return nether() ? wood.equals("crimson") ? "minecraft:nether_wart_block" : "minecraft:warped_wart_block"
				: "minecraft:" + wood + "_leaves"; }
		String sapling() { return "minecraft:" + wood + (nether() ? "_fungus" : "_sapling"); }
	}
	private static final double SHROOMLIGHTS = 2; // per nether tree
	static final List<Tree> TREES = List.of(
			new Tree("Oak", "oak", 5, 55, 0.05, true, 1),
			new Tree("Birch", "birch", 6, 55, 0.05, false, 1),
			new Tree("Spruce", "spruce", 6.5, 66, 0.05, false, 1),
			new Tree("Big Spruce", "spruce", 81, 324, 0.05, false, 4),
			new Tree("Jungle", "jungle", 8, 55, 0.025, false, 1),
			new Tree("Big Jungle", "jungle", 87, 273, 0.025, false, 4),
			new Tree("Acacia", "acacia", 8.4, 75, 0.05, false, 1),
			new Tree("Dark Oak", "dark_oak", 42, 121, 0.05, true, 4),
			new Tree("Pale Oak", "pale_oak", 42, 121, 0.05, false, 4),
			new Tree("Crimson", "crimson", 9.2, 63, 0, false, 1),
			new Tree("Warped", "warped", 9.2, 63, 0, false, 1));

	record TreeValue(Tree tree, double logs, double extras, String craft) {
		double total() { return logs + extras; }
	}

	private static double priceOf(String id) {
		Price p = prices.get(id);
		return p == null ? 0 : p.price();
	}

	// count is how many you get from one log, perLog is what they sell for
	record LogCraft(String id, double count, double perLog) {}

	private static final Map<Tree, List<LogCraft>> logCrafts = new HashMap<>();
	private static List<Craft> logCraftsFrom;

	// Everything you can make from only this tree's logs, best first
	static List<LogCraft> logCrafts(Tree t) {
		List<Craft> all = scratch;
		if (logCraftsFrom != all) {
			logCrafts.clear();
			logCraftsFrom = all;
		}
		return logCrafts.computeIfAbsent(t, tree -> {
			List<LogCraft> list = new ArrayList<>();
			for (Craft c : all) {
				if (c.materials().size() != 1) continue;
				var only = c.materials().entrySet().iterator().next();
				// Ladders, chests and other plain wood items work with any log. Charcoal can't be made from nether stems.
				boolean plain = only.getKey().matches(".*_(log|stem)") && TREES.stream().noneMatch(x -> c.id().contains(x.wood()))
						&& !c.id().matches(".*(cherry|mangrove).*") && !(tree.nether() && c.route().contains("minecraft:charcoal"));
				if (only.getKey().equals(tree.log()) || plain) list.add(new LogCraft(c.id(), (double) c.count() / only.getValue(), c.value() / only.getValue()));
			}
			list.sort(Comparator.comparingDouble((LogCraft x) -> -x.perLog()));
			return list;
		});
	}

	static TreeValue treeValue(Tree t) {
		double each = priceOf(t.log());
		String craft = null;
		if (config.craftLogs && !logCrafts(t).isEmpty() && logCrafts(t).get(0).perLog() > each) {
			each = logCrafts(t).get(0).perLog();
			craft = logCrafts(t).get(0).id();
		}
		// Shears give the leaf blocks. Otherwise leaves drop saplings, sticks (2%, 1 or 2) and apples (0.5%).
		double extras = t.nether() ? t.leaves() * priceOf(t.leaf()) + SHROOMLIGHTS * priceOf("minecraft:shroomlight")
				: config.shears ? t.leaves() * priceOf(t.leaf())
				: t.leaves() * (t.saplingChance() * priceOf(t.sapling()) + 0.03 * priceOf("minecraft:stick")
				+ (t.apples() ? 0.005 * priceOf("minecraft:apple") : 0));
		extras -= t.saplings() * priceOf(t.sapling()); // the ones you replant
		return new TreeValue(t, t.logs() * each, extras, craft);
	}

	// ---------- bone meal ----------

	record Drop(String id, double n) {}
	// boneMeal is the average needed for one harvest. The first drop is the main one.
	record Crop(String name, double boneMeal, List<Drop> drops, String note, Tree tree) {}
	record CropValue(Crop crop, double money, String craft) {} // money per bone meal

	private static Crop crop(String name, double boneMeal, String note, Object... drops) {
		List<Drop> list = new ArrayList<>();
		for (int i = 0; i < drops.length; i += 2) list.add(new Drop("minecraft:" + drops[i], ((Number) drops[i + 1]).doubleValue()));
		return new Crop(name, boneMeal, list, note, null);
	}

	// Java Edition growing rules. Random ones are averages from simulating thousands of uses.
	// Anything you have to plant again is already taken off.
	private static List<Crop> buildCrops(boolean fortune) {
		double bonus = (fortune ? 6 : 3) * 4 / 7.0; // extra drops, Fortune III doubles the chances to get more
		List<Crop> list = new ArrayList<>(List.of(
				crop("Wheat", 2.39, "", "wheat", 1, "wheat_seeds", bonus),
				crop("Carrots", 2.39, "", "carrot", 1 + bonus),
				crop("Potatoes", 2.39, "", "potato", 1 + bonus),
				crop("Beetroot", 4, "", "beetroot", 1, "beetroot_seeds", bonus),
				crop("Torchflower", 2, "Uses up a seed", "torchflower", 1, "torchflower_seeds", -1),
				crop("Pitcher Plant", 4, "Uses up a pod", "pitcher_plant", 1, "pitcher_pod", -1),
				crop("Cocoa", 2, "", "cocoa_beans", 2),
				crop("Sweet Berries", 1, "Pick at the third stage", "sweet_berries", 1.5),
				crop("Glow Berries", 1, "", "glow_berries", 1),
				crop("Bamboo", 1, "", "bamboo", 1.5),
				crop("Kelp", 1, "", "kelp", 1),
				crop("Seagrass", 1, "Needs shears, open sea floor", "seagrass", 28),
				crop("Weeping Vines", 1, "Needs shears", "weeping_vines", 2.9),
				crop("Twisting Vines", 1, "Needs shears", "twisting_vines", 2.9),
				crop("Grass", 1, "Needs shears, open grass", "short_grass", 22.5),
				crop("Short Dry Grass", 1, "Use it on tall dry grass, needs shears", "short_dry_grass", 1),
				crop("Tall Dry Grass", 2, "Grow a short one, then use it on that. Needs shears", "tall_dry_grass", 1),
				crop("Fern", 1, "Makes a large fern, which shears turn into 2", "fern", 1),
				crop("Moss", 1, "Needs stone around it to turn into moss", "moss_block", 26.9, "moss_carpet", 4.4, "azalea", 1.2,
						"flowering_azalea", 0.7, "short_grass", 12.2),
				crop("Pale Moss", 1, "Needs stone around it to turn into moss", "pale_moss_block", 26.9, "pale_moss_carpet", 7, "short_grass", 12.6),
				crop("Crimson Nylium", 1, "Open nylium", "crimson_roots", 6.4, "crimson_fungus", 0.8, "warped_fungus", 0.1),
				crop("Warped Nylium", 1, "Open nylium, shears for sprouts", "warped_roots", 6.2, "warped_fungus", 0.95, "crimson_roots", 0.1,
						"crimson_fungus", 0.1, "nether_sprouts", 4.6),
				crop("Big Brown Mushroom", 2.5, "Needs Silk Touch", "brown_mushroom_block", 45, "mushroom_stem", 5.4, "brown_mushroom", -1),
				crop("Big Red Mushroom", 2.5, "Needs Silk Touch", "red_mushroom_block", 45, "mushroom_stem", 5.4, "red_mushroom", -1),
				crop("Big Dripleaf", 1, "", "big_dripleaf", 1),
				crop("Hanging Roots", 1, "Needs shears, under rooted dirt", "hanging_roots", 1),
				crop("Glow Lichen", 1, "Needs shears", "glow_lichen", 1),
				crop("Pale Hanging Moss", 1, "Needs shears", "pale_hanging_moss", 1),
				crop("Mangrove Propagule", 5, "Under mangrove leaves", "mangrove_propagule", 1)));
		for (String one : "sunflower lilac rose_bush peony pink_petals wildflowers bush firefly_bush".split(" "))
			list.add(crop(null, 1, "", one, 1));
		for (String one : "dandelion poppy allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley".split(" "))
			list.add(crop(null, 1, "Flower forest, where this flower grows. Shears for grass", one, 2.9, "short_grass", 22.5));
		list.add(crop(null, 1, "Swamp. Shears for grass", "blue_orchid", 2.9, "short_grass", 22.5));
		// saplings grow in two steps that each work 45% of the time, fungi in one step that works 40% of the time
		for (Tree t : TREES) list.add(new Crop(t.name() + (t.nether() ? " Fungus" : " Tree"), t.nether() ? 2.5 : 4.44,
				List.of(new Drop(t.log(), t.logs())), "", t));
		return list;
	}
	private static final List<Crop> CROPS = buildCrops(false), CROPS_FORTUNE = buildCrops(true);

	private static List<Craft> usesFrom;
	private static final Map<String, LogCraft> uses = new HashMap<>();

	// The best thing to craft from only this item, or null
	private static LogCraft bestUse(String id) {
		List<Craft> all = scratch;
		if (usesFrom != all) {
			uses.clear();
			usesFrom = all;
			for (Craft c : all) {
				if (c.materials().size() != 1) continue;
				var only = c.materials().entrySet().iterator().next();
				LogCraft use = new LogCraft(c.id(), (double) c.count() / only.getValue(), c.value() / only.getValue());
				uses.merge(only.getKey(), use, (x, y) -> x.perLog() >= y.perLog() ? x : y);
			}
		}
		LogCraft best = uses.get(id);
		return config.craftLogs && best != null && best.perLog() > priceOf(id) ? best : null;
	}

	static CropValue cropValue(Crop c) {
		if (c.tree() != null) {
			TreeValue v = treeValue(c.tree());
			return new CropValue(c, v.total() / c.boneMeal(), v.craft());
		}
		double money = 0;
		for (Drop d : c.drops()) {
			LogCraft use = d.n() > 0 ? bestUse(d.id()) : null;
			money += d.n() * (use == null ? priceOf(d.id()) : use.perLog());
		}
		LogCraft main = bestUse(c.drops().get(0).id());
		return new CropValue(c, money / c.boneMeal(), main == null ? null : main.id());
	}

	private static List<CropValue> sortedCrops() {
		List<CropValue> list = new ArrayList<>();
		for (Crop c : config.fortune ? CROPS_FORTUNE : CROPS) list.add(cropValue(c));
		list.sort(Comparator.comparingDouble((CropValue v) -> -v.money()));
		return list;
	}

	// ---------- rankings ----------

	record Sale(String id, double units, double money, int rank) {}
	// sold is the exact all-time total from the website, money per item is an estimate
	record TopPlayer(String name, double sold, int rank, double overall, int first, int second, int third,
					 double achievements, List<Sale> sales) {}

	// ---------- easy #1 spots ----------

	record Easy(Price price, String holder, double top, double mine, double need) {}

	// How many more of each item you would have to sell to become its #1 seller
	static List<Easy> easySpots(Collection<Price> all, String me, List<TopPlayer> players) {
		Map<String, Double> sold = new HashMap<>();
		for (TopPlayer p : players) if (p.name().equals(me)) for (Sale x : p.sales()) sold.put(x.id(), x.units());
		List<Easy> list = new ArrayList<>();
		for (Price p : all) {
			Seller best = null;
			double mine = sold.getOrDefault(p.id(), 0.0);
			for (Seller x : p.sellers()) {
				if (x.name().equals(me)) mine = Math.max(mine, x.units());
				else if (best == null || x.units() > best.units()) best = x;
			}
			double top = best == null ? 0 : best.units();
			if (mine > top) continue; // already yours
			list.add(new Easy(p, best == null ? null : best.name(), top, mine, top + 1 - mine));
		}
		list.sort(Comparator.comparingDouble(Easy::need).thenComparingDouble(e -> -e.price().price()));
		return list;
	}

	// ---------- sell or wait ----------

	record Stock(Price price, int count) {
		double worth() { return price.price() * count; }
	}

	// Follows the recent direction of the price. A guess, not a promise.
	static String advice(Price p) {
		if (p.d1() <= -3 || p.h1() <= -0.5) return "§cSell soon";
		if (p.d1() >= 1 && p.h1() >= 0) return "§aWait";
		return "§eEither";
	}

	private static List<Stock> stock() {
		var self = Minecraft.getInstance().player;
		if (self == null) return List.of();
		Map<String, Integer> counts = new HashMap<>();
		Inventory inventory = self.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack item = inventory.getItem(i);
			if (!item.isEmpty()) counts.merge(idOf(item), item.getCount(), Integer::sum);
		}
		List<Stock> list = new ArrayList<>();
		counts.forEach((id, n) -> { if (prices.containsKey(id)) list.add(new Stock(prices.get(id), n)); });
		list.sort(Comparator.comparingDouble((Stock x) -> -x.worth()));
		return list;
	}

	private static final String RANK_URL = "https://mergemc.net/rankings/data/rankings.json";
	private static volatile List<TopPlayer> ranked = List.of();
	private static volatile String rankStatus = "Loading rankings...";
	private static volatile long lastRanks;

	// ---------- what a player sold lately ----------

	private static volatile Map<String, double[]> lastHour = Map.of(); // units and money of each item, all players together

	// How much every player had sold at one moment. Two of them show what changed in between.
	static class Snapshot {
		long time;
		Map<String, Map<String, Double>> sold = new HashMap<>();
	}
	private static final Path SNAPSHOT_FILE = FabricLoader.getInstance().getConfigDir().resolve("loxmergemc-rankings.json");
	static volatile Snapshot before, latest;
	private static volatile boolean ranksWanted;

	// measured is false when it's only a guess from what sold in the last hour
	record Recent(boolean measured, long since, List<Sale> sales) {
		double total() { return sales.stream().mapToDouble(Sale::money).sum(); }
	}

	private static void remember(long time, List<TopPlayer> players) {
		Snapshot now = new Snapshot();
		now.time = time;
		for (TopPlayer p : players) {
			Map<String, Double> units = new HashMap<>();
			for (Sale x : p.sales()) units.put(x.id(), x.units());
			now.sold.put(p.name(), units);
		}
		if (latest == null) {
			try {
				if (Files.exists(SNAPSHOT_FILE)) latest = new Gson().fromJson(Files.readString(SNAPSHOT_FILE), Snapshot.class);
			} catch (Exception e) { e.printStackTrace(); }
		}
		if (latest != null && time <= latest.time) return; // the website hasn't updated yet
		before = latest;
		latest = now;
		try { Files.writeString(SNAPSHOT_FILE, new Gson().toJson(now)); }
		catch (Exception e) { e.printStackTrace(); }
	}

	static Recent recentSales(TopPlayer who) {
		List<Sale> list = new ArrayList<>();
		Snapshot from = before, to = latest;
		boolean measured = from != null && to != null && from.sold.containsKey(who.name());
		for (Sale x : who.sales()) {
			if (measured) {
				double units = x.units() - from.sold.get(who.name()).getOrDefault(x.id(), 0.0);
				if (units > 0) list.add(new Sale(x.id(), units, units * sellPriceOf(x.id()), x.rank()));
			} else {
				// their part of everything ever sold, times what sold in the last hour
				double[] hour = lastHour.get(x.id());
				Price p = sellPrices.get(x.id());
				if (hour == null || hour[1] <= 0 || p == null || p.allUnits() <= 0) continue;
				double part = Math.min(1, x.units() / p.allUnits());
				if (hour[1] * part >= 1) list.add(new Sale(x.id(), hour[0] * part, hour[1] * part, x.rank()));
			}
		}
		list.sort(Comparator.comparingDouble((Sale x) -> -x.money()));
		return new Recent(measured, measured ? to.time - from.time : 3_600_000, list);
	}

	// It's a big file, so it only loads after you open Baltop, then at most every 30 minutes
	private static void fetchRanks() {
		if (prices.isEmpty() || System.currentTimeMillis() - lastRanks < 1_800_000) return;
		lastRanks = System.currentTimeMillis();
		HttpRequest request = HttpRequest.newBuilder(URI.create(RANK_URL))
				.header("User-Agent", "LoxMergeMC/37.0").timeout(Duration.ofSeconds(60)).build();
		HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(response -> {
			if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
			List<TopPlayer> players = parseRanks(response.body(), sellPrices);
			if (!players.isEmpty()) remember(ranksTime, players);
			ranked = players;
			rankStatus = "No players found.";
		}).exceptionally(e -> {
			rankStatus = "Couldn't load the rankings, trying again in a minute.";
			lastRanks = System.currentTimeMillis() - 1_740_000;
			e.printStackTrace();
			return null;
		});
	}

	private static volatile long ranksTime;

	static List<TopPlayer> parseRanks(String body, Map<String, Price> prices) {
		List<TopPlayer> list = new ArrayList<>();
		JsonObject root = JsonParser.parseString(body).getAsJsonObject();
		ranksTime = root.has("generatedAt") ? (long) num(root, "generatedAt") : System.currentTimeMillis();
		for (JsonElement element : root.getAsJsonArray("players")) {
			JsonObject o = element.getAsJsonObject();
			List<Sale> sales = new ArrayList<>();
			if (o.has("items") && o.get("items").isJsonArray()) for (JsonElement e : o.getAsJsonArray("items")) {
				JsonObject item = e.getAsJsonObject();
				String id = item.get("key").getAsString();
				double units = num(item, "units");
				Price p = prices.get(id);
				double average = p == null || p.allUnits() == 0 ? 0 : p.allPaid() / p.allUnits();
				sales.add(new Sale(id, units, units * average, (int) num(item, "rank")));
			}
			sales.sort(Comparator.comparingDouble((Sale x) -> -x.money()));
			int[] places = new int[3];
			if (o.has("placements") && o.get("placements").isJsonArray()) {
				JsonArray a = o.getAsJsonArray("placements");
				for (int i = 0; i < Math.min(3, a.size()); i++) places[i] = a.get(i).getAsInt();
			}
			double achievements = o.has("scores") && o.get("scores").isJsonObject() ? num(o.getAsJsonObject("scores"), "achievements") : 0;
			list.add(new TopPlayer(o.get("name").getAsString(), num(o, "salesMinor") / 100, (int) num(o, "rank"),
					num(o, "overall"), places[0], places[1], places[2], achievements, sales));
		}
		return list;
	}

	private static void save() {
		try { Files.writeString(FILE, new Gson().toJson(config)); }
		catch (Exception e) { e.printStackTrace(); }
	}

	private static void fetch() {
		lastFetch = System.currentTimeMillis();
		HttpRequest request = HttpRequest.newBuilder(URI.create(URL))
				.header("User-Agent", "LoxMergeMC/37.0").timeout(Duration.ofSeconds(30)).build();
		HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(response -> {
			if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
			Map<String, Price> latest = parse(response.body());
			sellPrices = latest;
			remember(latest, System.currentTimeMillis());
			applyPrices();
			status = "Updated " + java.time.LocalTime.now().withNano(0);
			fresh = true;
		}).exceptionally(e -> {
			status = "Couldn't load, retrying soon";
			lastFetch = System.currentTimeMillis() - 540_000; // try again in a minute
			e.printStackTrace();
			return null;
		});
	}

	// ---------- your own prices ----------

	// The price you set for an item, or null. Bones and bone meal follow each other: 1 bone = 3 bone meal.
	static Double myPrice(String id) {
		Double own = config.mine.get(id);
		if (own != null) return own;
		if (id.equals("minecraft:bone_meal")) {
			Double bone = config.mine.get("minecraft:bone");
			return bone == null ? null : bone / 3;
		}
		if (id.equals("minecraft:bone")) {
			Double meal = config.mine.get("minecraft:bone_meal");
			return meal == null ? null : meal * 3;
		}
		return null;
	}

	// 0 or less removes your price
	static synchronized void setMyPrice(String id, double price) {
		if (price > 0) config.mine.put(id, price); else config.mine.remove(id);
		applyPrices();
	}

	// Puts your prices over the /sell ones, then works out crafting again
	static synchronized void applyPrices() {
		Map<String, Price> latest = sellPrices;
		if (latest.isEmpty()) return;
		Map<String, Price> map = new LinkedHashMap<>(latest);
		Set<String> ids = new LinkedHashSet<>(config.mine.keySet());
		ids.add("minecraft:bone");
		ids.add("minecraft:bone_meal");
		for (String id : ids) {
			Double own = myPrice(id);
			if (own == null) continue;
			Price p = map.get(id);
			map.put(id, p == null ? new Price(id, own, 0, 0, 0, 0, 0, 0, 0, List.of(), 0, 0)
					: new Price(id, own, p.h1(), p.d1(), p.d7(), p.d30(), p.sold(), p.paid(), p.allPaid(), p.sellers(), p.allUnits(), p.lastSold()));
		}
		prices = map;
		try {
			if (recipes == null) recipes = loadRecipes(latest.keySet());
			crafts = findCrafts(recipes, map);
			scratch = findScratch(recipes, map);
		} catch (Exception e) { e.printStackTrace(); }
	}

	private static double sellPriceOf(String id) {
		Price p = sellPrices.get(id);
		return p == null ? 0 : p.price();
	}

	// ---------- price history ----------

	record Point(long time, double price) {}
	private static final Path HISTORY = FabricLoader.getInstance().getConfigDir().resolve("loxmergemc-history.json");
	private static final long HOUR = 3_600_000, DAY = 24 * HOUR;
	// prices the website gives for 30 days, 7 days, 24 hours and 1 hour ago
	private static volatile Map<String, double[]> older = Map.of();
	private static final long[] AGES = {30 * DAY, 7 * DAY, DAY, HOUR};
	// prices the mod has seen itself, one point each time the price changed
	private static Map<String, List<Point>> history;

	static synchronized void remember(Map<String, Price> latest, long now) {
		loadHistory();
		boolean changed = false;
		for (Price p : latest.values()) {
			List<Point> list = history.computeIfAbsent(p.id(), id -> new ArrayList<>());
			if (!list.isEmpty() && list.get(list.size() - 1).price() == p.price()) continue;
			list.add(new Point(now, p.price()));
			thin(list, now);
			changed = true;
		}
		if (!changed) return;
		try { Files.writeString(HISTORY, new Gson().toJson(history)); }
		catch (Exception e) { e.printStackTrace(); }
	}

	// Drops points over 30 days old, and keeps one every 6 hours once they are over 2 days old
	private static void thin(List<Point> list, long now) {
		list.removeIf(x -> now - x.time() > 30 * DAY);
		for (int i = list.size() - 2; i > 0; i--)
			if (now - list.get(i).time() > 2 * DAY && list.get(i).time() / (6 * HOUR) == list.get(i - 1).time() / (6 * HOUR)) list.remove(i);
	}

	private static void loadHistory() {
		if (history != null) return;
		history = new HashMap<>();
		try {
			if (!Files.exists(HISTORY)) return;
			for (var entry : JsonParser.parseString(Files.readString(HISTORY)).getAsJsonObject().entrySet()) {
				List<Point> list = new ArrayList<>();
				for (JsonElement e : entry.getValue().getAsJsonArray()) {
					JsonObject o = e.getAsJsonObject();
					list.add(new Point(o.get("time").getAsLong(), o.get("price").getAsDouble()));
				}
				history.put(entry.getKey(), list);
			}
		} catch (Exception e) { e.printStackTrace(); }
	}

	// Everything known about one item from the last "span", oldest first, ending with the price now
	static synchronized List<Point> points(String id, long span, long now) {
		loadHistory();
		TreeMap<Long, Double> all = new TreeMap<>();
		double[] old = older.get(id);
		if (old != null) for (int i = 0; i < AGES.length; i++) if (old[i] > 0) all.put(now - AGES[i], old[i]);
		for (Point x : history.getOrDefault(id, List.of())) all.put(x.time(), x.price());
		Price p = sellPrices.get(id);
		if (p != null) all.put(now, p.price());
		List<Point> list = new ArrayList<>();
		all.tailMap(now - span).forEach((time, price) -> list.add(new Point(time, price)));
		return list;
	}

	private static Map<String, Price> parse(String body) {
		Map<String, Price> map = new LinkedHashMap<>();
		Map<String, double[]> hour = new HashMap<>();
		Map<String, double[]> before = new HashMap<>();
		for (JsonElement element : JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("items")) {
			JsonObject o = element.getAsJsonObject();
			double now = num(o, "p");
			if (now <= 0) continue;
			List<Seller> sellers = new ArrayList<>();
			if (o.has("ts") && o.get("ts").isJsonArray()) {
				for (JsonElement s : o.getAsJsonArray("ts")) {
					sellers.add(new Seller(s.getAsJsonObject().get("n").getAsString(),
							s.getAsJsonObject().get("u").getAsDouble()));
				}
			}
			String id = o.get("k").getAsString();
			if (o.has("vol") && o.getAsJsonArray("vol").size() > 5) {
				JsonArray v = o.getAsJsonArray("vol");
				hour.put(id, new double[] {v.get(0).getAsDouble(), v.get(4).getAsDouble() / 100});
			}
			before.put(id, new double[] {num(o, "p720") / 100, num(o, "p168") / 100, num(o, "p24") / 100, num(o, "p1") / 100});
			map.put(id, new Price(id, now / 100, change(now, o, "p1"), change(now, o, "p24"),
					change(now, o, "p168"), change(now, o, "p720"), num(o, "u24"),
					o.has("vol") && o.getAsJsonArray("vol").size() > 5
							? o.getAsJsonArray("vol").get(5).getAsDouble() / 100 : 0,
					num(o, "rev") / 100, sellers, num(o, "u"), (long) num(o, "ls")));
		}
		lastHour = hour;
		older = before;
		return map;
	}

	// ---------- crafting ----------

	// Reads Minecraft's own recipe files
	private static List<Recipe> loadRecipes(Set<String> ids) throws Exception {
		List<Recipe> list = new ArrayList<>();
		Optional<Path> folder = FabricLoader.getInstance().getModContainer("minecraft")
				.flatMap(m -> m.findPath("data/minecraft/recipe"));
		if (folder.isPresent()) {
			try (var files = Files.list(folder.get())) {
				for (Path file : (Iterable<Path>) files::iterator) {
					if (file.toString().endsWith(".json")) readRecipe(Files.readString(file), list);
				}
			}
		} else {
			for (String id : ids) {
				String json = resource("recipe/" + baseId(id).replace("minecraft:", ""));
				if (json != null) readRecipe(json, list);
			}
		}
		return list;
	}

	private static String resource(String path) {
		try (var in = Minecraft.class.getResourceAsStream("/data/minecraft/" + path + ".json")) {
			return in == null ? null : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		} catch (Exception e) { return null; }
	}

	static void readRecipe(String json, List<Recipe> list) {
		try {
			JsonObject o = JsonParser.parseString(json).getAsJsonObject();
			String type = o.get("type").getAsString().replace("minecraft:", "");
			List<List<String>> slots = new ArrayList<>();
			switch (type) {
				case "crafting_shaped" -> {
					JsonObject key = o.getAsJsonObject("key");
					for (JsonElement row : o.getAsJsonArray("pattern"))
						for (char c : row.getAsString().toCharArray())
							if (c != ' ') slots.add(options(key.get(String.valueOf(c))));
				}
				case "crafting_shapeless" -> {
					for (JsonElement e : o.getAsJsonArray("ingredients")) slots.add(options(e));
				}
				case "stonecutting", "smelting" -> slots.add(options(o.get("ingredient")));
				default -> { return; }
			}
			JsonElement result = o.get("result");
			String out;
			int count = 1;
			if (result.isJsonObject()) {
				JsonObject r = result.getAsJsonObject();
				if (r.has("components")) return;
				out = r.get("id").getAsString();
				if (r.has("count")) count = r.get("count").getAsInt();
			} else out = result.getAsString();
			list.add(new Recipe(full(out), count, slots));
		} catch (Exception e) { /* skip recipes with an unknown format */ }
	}

	private static String full(String id) { return id.contains(":") ? id : "minecraft:" + id; }

	private static List<String> options(JsonElement e) {
		List<String> list = new ArrayList<>();
		addOptions(e, list, 0);
		return list;
	}

	private static void addOptions(JsonElement e, List<String> list, int depth) {
		if (e == null || depth > 8) return;
		if (e.isJsonArray()) {
			for (JsonElement x : e.getAsJsonArray()) addOptions(x, list, depth + 1);
		} else if (e.isJsonObject()) {
			JsonObject o = e.getAsJsonObject();
			if (o.has("tag")) addOptions(new JsonPrimitive("#" + o.get("tag").getAsString()), list, depth + 1);
			else addOptions(o.has("item") ? o.get("item") : o.get("id"), list, depth + 1);
		} else if (e.getAsString().startsWith("#")) {
			String tag = resource("tags/item/" + e.getAsString().substring(1).replace("minecraft:", ""));
			if (tag != null) addOptions(JsonParser.parseString(tag).getAsJsonObject().get("values"), list, depth + 1);
		} else list.add(full(e.getAsString()));
	}

	// Works out the cheapest materials for every item, including multi-step crafts (log -> planks -> slabs)
	static List<Craft> findCrafts(List<Recipe> recipes, Map<String, Price> prices) {
		Map<String, Double> cost = new HashMap<>();
		Map<String, Recipe> via = new HashMap<>();
		prices.forEach((id, p) -> cost.put(id, p.price()));
		for (int round = 0; round < 8; round++) {
			boolean changed = false;
			for (Recipe r : recipes) {
				double unit = unitCost(r, cost);
				if (unit < cost.getOrDefault(r.out(), Double.MAX_VALUE) * 0.999999) {
					cost.put(r.out(), unit);
					via.put(r.out(), r);
					changed = true;
				}
			}
			if (!changed) break;
		}
		return buildCrafts(cost, via, prices);
	}

	// Things you farm or mine instead of crafting, even if a recipe exists
	private static final Pattern BASIC = Pattern.compile("minecraft:(\\w+_ingot|\\w+_nugget|\\w+_wool|redstone|coal|diamond|emerald"
			+ "|lapis_lazuli|quartz|bamboo|wheat|slime_ball|honeycomb|string|bone_meal|\\w+_log|\\w+_stem|cobblestone)");
	private static final Pattern SHORTCUT = Pattern.compile("bamboo|minecraft:stripped_|_wood$|_hyphae$");

	// Everything has to be made from basic materials, so ladders start at logs and not at bought sticks
	static List<Craft> findScratch(List<Recipe> recipes, Map<String, Price> prices) {
		List<Recipe> usable = new ArrayList<>();
		for (Recipe r : recipes) {
			if (BASIC.matcher(r.out()).matches()) continue;
			// skip unpacking, like one hay bale into 9 wheat
			if (r.slots().size() == 1 && r.count() > 1 && recipes.stream().anyMatch(o -> r.slots().get(0).contains(o.out())
					&& o.slots().size() > 1 && o.slots().stream().allMatch(slot -> slot.contains(r.out())))) continue;
			List<List<String>> slots = new ArrayList<>();
			for (List<String> slot : r.slots()) {
				List<String> plain = slot.stream().filter(id -> !SHORTCUT.matcher(id).find()).toList();
				slots.add(plain.isEmpty() ? slot : plain);
			}
			if (r.out().equals("minecraft:stick") && slots.stream().allMatch(slot -> slot.stream().allMatch(id -> id.contains("bamboo")))) continue;
			usable.add(new Recipe(r.out(), r.count(), slots));
		}
		Set<String> made = new HashSet<>();
		for (Recipe r : usable) made.add(r.out());
		Map<String, Double> cost = new HashMap<>();
		Map<String, Recipe> via = new HashMap<>();
		prices.forEach((id, p) -> { if (!made.contains(id)) cost.put(id, p.price()); });
		for (int round = 0; round < 12; round++) {
			boolean changed = false;
			for (Recipe r : usable) {
				double unit = unitCost(r, cost);
				if (unit < cost.getOrDefault(r.out(), Double.MAX_VALUE) * 0.999999) {
					cost.put(r.out(), unit);
					via.put(r.out(), r);
					changed = true;
				}
			}
			if (!changed) break;
		}
		return buildCrafts(cost, via, prices);
	}

	// The steps to an item, following its most valuable ingredient: log, planks, stick, ladder
	private static List<String> route(String id, Map<String, Double> cost, Map<String, Recipe> via) {
		LinkedList<String> steps = new LinkedList<>(List.of(id));
		while (steps.size() < 9 && via.containsKey(steps.getFirst())) {
			String next = null;
			for (List<String> slot : via.get(steps.getFirst()).slots()) {
				String best = cheapest(slot, cost);
				if (next == null || cost.get(best) > cost.get(next)) next = best;
			}
			if (next == null || steps.contains(next)) break;
			steps.addFirst(next);
		}
		return List.copyOf(steps);
	}

	private static Craft craftOf(List<Craft> list, String id) {
		for (Craft c : list) if (c.id().equals(id)) return c;
		return null;
	}

	private static String steps(Craft c) {
		StringJoiner text = new StringJoiner(" §a>§r ");
		for (String id : c.route()) text.add(name(id));
		return text.toString();
	}

	private static List<Craft> buildCrafts(Map<String, Double> cost, Map<String, Recipe> via, Map<String, Price> prices) {
		List<Craft> list = new ArrayList<>();
		via.forEach((id, r) -> {
			Price p = prices.get(id);
			if (p == null) return;
			Map<String, Double> base = new LinkedHashMap<>();
			expand(id, 1, cost, via, base, 0);
			int batch = 0;
			for (int n = 1; n <= 576 && batch == 0; n++) {
				boolean whole = true;
				for (double a : base.values()) whole &= Math.abs(a * n - Math.rint(a * n)) < 0.001;
				if (whole) batch = n;
			}
			if (batch == 0 || base.containsKey(id)) return;
			Map<String, Integer> materials = new LinkedHashMap<>();
			double raw = 0;
			boolean farm = true;
			for (var e : base.entrySet()) {
				int amount = (int) Math.rint(e.getValue() * batch);
				Price m = prices.get(e.getKey());
				if (m == null) return;
				materials.put(e.getKey(), amount);
				raw += amount * m.price();
				farm &= farmable(e.getKey());
			}
			if (p.price() * batch > raw) list.add(new Craft(id, batch, materials, raw, p.price() * batch, farm, route(id, cost, via)));
		});
		return list;
	}

	private static double unitCost(Recipe r, Map<String, Double> cost) {
		double total = 0;
		for (List<String> slot : r.slots()) {
			String best = cheapest(slot, cost);
			if (best == null) return Double.MAX_VALUE;
			total += cost.get(best);
		}
		return r.slots().isEmpty() ? Double.MAX_VALUE : total / r.count();
	}

	private static String cheapest(List<String> slot, Map<String, Double> cost) {
		String best = null;
		for (String id : slot) if (cost.containsKey(id) && (best == null || cost.get(id) < cost.get(best))) best = id;
		return best;
	}

	private static void expand(String id, double amount, Map<String, Double> cost, Map<String, Recipe> via,
							   Map<String, Double> base, int depth) {
		Recipe r = via.get(id);
		if (r == null || depth > 10) { base.merge(id, amount, Double::sum); return; }
		for (List<String> slot : r.slots()) expand(cheapest(slot, cost), amount / r.count(), cost, via, base, depth + 1);
	}

	private static String materials(Craft c) {
		StringJoiner text = new StringJoiner(" + ");
		c.materials().forEach((id, n) -> text.add(n + " " + name(id)));
		return text.toString();
	}

	private static boolean home = true; // standing on your own island

	// ---------- inventory and session ----------

	private static String idOf(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static void drawValue(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen) {
		if (!config.chestValue) return;
		double mine = 0, chest = 0;
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			Price p = prices.get(idOf(stack));
			if (p == null) continue;
			if (slot.container instanceof Inventory) mine += p.price() * stack.getCount();
			else chest += p.price() * stack.getCount();
		}
		String text = "§aInventory §e" + money(mine);
		if (!(screen instanceof InventoryScreen)) text = "§aChest §e" + money(chest) + "   " + text;
		Minecraft client = Minecraft.getInstance();
		int w = client.font.width(text), x = (screen.width - w) / 2;
		panel(g, x - 8, 1, x + w + 8, 18, 4, 0xF0102818, EDGE);
		brackets(g, x - 8, 1, x + w + 8, 18, 6, LASER);
		g.text(client.font, text, x, 6, CREAM);
	}

	// ---------- cockpit look ----------

	private static final int LASER = 0xFF9DFFB0, GLASS = 0xD0102818, EDGE = 0xFF3E7D4B;

	// A panel with cut corners and a thin edge
	private static void panel(GuiGraphicsExtractor g, int x, int y, int r, int b, int cut, int fill, int edge) {
		for (int i = 0; i < cut; i++) {
			g.fill(x + cut - i, y + i, r - cut + i, y + i + 1, fill);
			g.fill(x + cut - i, b - i - 1, r - cut + i, b - i, fill);
			g.fill(x + cut - i - 1, y + i, x + cut - i, y + i + 1, edge);
			g.fill(r - cut + i, y + i, r - cut + i + 1, y + i + 1, edge);
			g.fill(x + cut - i - 1, b - i - 1, x + cut - i, b - i, edge);
			g.fill(r - cut + i, b - i - 1, r - cut + i + 1, b - i, edge);
		}
		g.fill(x, y + cut, r, b - cut, fill);
		g.fill(x + cut, y, r - cut, y + 1, edge);
		g.fill(x + cut, b - 1, r - cut, b, edge);
		g.fill(x, y + cut, x + 1, b - cut, edge);
		g.fill(r - 1, y + cut, r, b - cut, edge);
	}

	// Target-lock corners
	private static void brackets(GuiGraphicsExtractor g, int x, int y, int r, int b, int size, int color) {
		g.fill(x, y, x + size, y + 1, color);
		g.fill(x, y, x + 1, y + size, color);
		g.fill(r - size, y, r, y + 1, color);
		g.fill(r - 1, y, r, y + size, color);
		g.fill(x, b - 1, x + size, b, color);
		g.fill(x, b - size, x + 1, b, color);
		g.fill(r - size, b - 1, r, b, color);
		g.fill(r - 1, b - size, r, b, color);
	}

	private static int fade(int color, double alpha) {
		return (color & 0xFFFFFF) | (int) (Math.max(0, Math.min(1, alpha)) * 255) << 24;
	}

	// Shortens text to fit. Color codes don't take up room, so they aren't counted.
	private static String clip(String text, int width) {
		var font = Minecraft.getInstance().font;
		if (font.width(text) <= width) return text;
		String cut = text;
		while (!cut.isEmpty() && font.width(cut + "...") > width) cut = cut.substring(0, cut.length() - 1);
		return (cut.endsWith("§") ? cut.substring(0, cut.length() - 1) : cut) + "...";
	}

	// Splits text into lines that fit, and carries the color over to the next line
	private static List<String> wrap(String text, int width) {
		var font = Minecraft.getInstance().font;
		List<String> lines = new ArrayList<>();
		String line = "", color = "";
		for (String word : text.split(" ")) {
			String longer = line.isEmpty() ? color + word : line + " " + word;
			if (!line.isEmpty() && font.width(longer) > width) {
				lines.add(line);
				longer = color + word;
			}
			line = longer;
			int code = word.lastIndexOf('§');
			if (code >= 0 && code + 1 < word.length()) color = word.substring(code, code + 2);
		}
		if (!line.isEmpty()) lines.add(line);
		return lines;
	}

	private static double pulse(double speed) { return 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / speed); }

	private static void say(String text) { say(text, 5000); }

	private static void say(String text, long length) {
		if (notices.size() < 12) notices.add(new Notice(text, length));
	}

	// Shows two at a time, the rest wait their turn
	private static void drawNotices(GuiGraphicsExtractor g) {
		Minecraft client = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		notices.removeIf(n -> n.shown > 0 && now - n.shown > n.length);
		for (int i = 0; i < Math.min(2, notices.size()); i++) {
			Notice n = notices.get(i);
			if (n.shown == 0) n.shown = now;
			long age = now - n.shown, left = n.length - age;
			int w = Math.max(90, client.font.width(n.text) + 16);
			double slide = Math.max(0, 1 - Math.min(age, left) / 250.0); // slides in and out
			int x = client.getWindow().getGuiScaledWidth() - w - 4 + (int) (slide * (w + 8)), y = 4 + i * 32;
			panel(g, x, y, x + w, y + 28, 4, 0xF0102818, EDGE);
			if (age < 900) brackets(g, x - 2, y - 2, x + w + 2, y + 30, 8, fade(LASER, pulse(45)));
			g.fill(x + 3, y + 6, x + 5, y + 22, LASER);
			g.fill(x + 5, y + 26, x + 5 + (int) ((w - 10) * Math.max(0, left) / n.length), y + 27, CREAM);
			g.text(client.font, "§a§lLoxMergeMC", x + 9, y + 4, CREAM);
			g.text(client.font, n.text, x + 9, y + 15, CREAM);
		}
	}

	static double findBalance(String line) {
		Matcher m = BALANCE.matcher(line.replaceAll("§.", ""));
		return m.find() ? amount(m.group(1)) : -1;
	}

	// The text lines on your sidebar, or null if there is no sidebar
	private static List<String> sidebar(Minecraft client) {
		if (client.level == null) return null;
		Scoreboard board = client.level.getScoreboard();
		Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective == null) return null;
		List<String> lines = new ArrayList<>();
		for (PlayerScoreEntry entry : board.listPlayerScores(objective)) {
			lines.add(PlayerTeam.formatNameForTeam(board.getPlayersTeam(entry.owner()), entry.ownerName())
					.getString().replaceAll("§.", ""));
		}
		return lines;
	}

	private static void trackBalance(List<String> lines) {
		for (String line : lines) {
			double now = findBalance(line);
			if (now < 0) continue;
			if (balance < 0) { startBalance = now; if (sessionStart == 0) sessionStart = System.currentTimeMillis(); }
			balance = now;
			double goal = amount(config.goal);
			if (goal > 0 && now >= goal && !config.goalDone) {
				config.goalDone = true;
				save();
				say("§a§lGOAL REACHED! §rYou have §e" + money(now), 15_000);
			}
			return;
		}
	}

	// The sidebar says "Island yours" at home. On someone else's island the number isn't about you.
	static boolean atHome(List<String> lines) {
		for (String line : lines) {
			String text = line.trim().toLowerCase(Locale.ROOT);
			if (text.startsWith("island")) return text.contains("your");
		}
		return true;
	}

	static int findViewers(List<String> lines) {
		for (String line : lines) {
			Matcher m = VIEWERS.matcher(line);
			if (m.find()) return Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
		}
		return 0;
	}

	private static void clearViewers() {
		long now = System.currentTimeMillis();
		for (Visit v : new ArrayList<>(open)) endVisit(v, now);
		entered.clear();
		gone.clear();
		viewerCount = unmatched = 0;
		extraSince = 0;
	}

	// Moves a visit to the log and returns the message about it
	private static String endVisit(Visit v, long time) {
		open.remove(v);
		v.seconds = (int) Math.max(1, (time - v.start) / 1000);
		config.visits.add(0, v);
		while (config.visits.size() > 200) config.visits.remove(config.visits.size() - 1);
		save();
		return "§r" + v.name + " §7left after §a" + duration(v.seconds);
	}

	static String duration(long s) {
		if (s >= 3600) return s / 3600 + "h " + s % 3600 / 60 + "m";
		return s >= 60 ? s / 60 + "m " + s % 60 + "s" : s + "s";
	}

	// Compares the sidebar number with who is in spectator mode, and narrows down who each viewer could be.
	static List<String> viewerTick(int count, List<String> before, List<String> now, long time) {
		List<String> messages = new ArrayList<>();
		if (before != null) {
			for (String name : now) if (!before.contains(name)) entered.put(name, time);
			for (String name : before) if (!now.contains(name)) gone.put(name, time);
		}
		entered.keySet().retainAll(now);
		gone.keySet().removeAll(now);
		int old = viewerCount;
		viewerCount = count;

		// A viewer we had one name for stopped spectating
		for (Visit v : new ArrayList<>(open)) if (v.single() && !now.containsAll(v.who)) messages.add(endVisit(v, time));
		if (open.size() > count) {
			// The number dropped: if someone just stopped spectating too, that was the viewer
			for (Visit v : new ArrayList<>(open)) {
				if (open.size() <= count) break;
				String left = v.who.stream().filter(gone::containsKey).findFirst().orElse(null);
				if (left == null) continue;
				v.name = left;
				gone.remove(left);
				messages.add(endVisit(v, time));
			}
			// Nobody stopped spectating, so they moved to another island
			if (open.size() <= count) extraSince = 0;
			else if (extraSince == 0) extraSince = time;
			else if (time - extraSince >= 3000) {
				while (open.size() > count) {
					Visit out = open.stream().filter(v -> !v.single()).findFirst().orElse(open.get(0));
					messages.add(endVisit(out, extraSince));
				}
				extraSince = 0;
			}
		} else extraSince = 0;

		if (count > old) {
			unmatched += count - old;
			matchUntil = time + 3000;
		} else unmatched = Math.min(unmatched, count);
		if (unmatched > 0) {
			Set<String> known = new HashSet<>();
			for (Visit v : open) if (v.single()) known.addAll(v.who);
			List<String> others = new ArrayList<>(now);
			others.removeAll(known);
			List<String> recent = new ArrayList<>(others);
			recent.removeIf(name -> time - entered.getOrDefault(name, 0L) > 10_000);
			if (recent.size() >= unmatched || time >= matchUntil) {
				long start = Math.min(time, matchUntil - 3000);
				// No recent arrivals means they were already spectating, so it could be any of the others
				List<String> likely = recent.isEmpty() ? others : recent;
				List<Visit> added = new ArrayList<>();
				if (likely.size() <= unmatched) for (String name : likely) added.add(new Visit(start, List.of(name)));
				while (added.size() < unmatched) added.add(new Visit(start, others));
				if (likely.size() > unmatched) for (Visit v : added) { v.who.retainAll(likely); v.rename(); }
				open.addAll(added);
				unmatched = 0;
				Set<String> names = new LinkedHashSet<>();
				for (Visit v : added) names.add(v.name);
				messages.add("§a" + String.join(" and ", names) + " §7is " + (names.contains("Someone") ? "" : "probably ")
						+ "viewing your island (" + count + " total)");
			}
		}

		// Rule people out: whoever stopped spectating while the number stayed the same wasn't here
		if (open.size() == count) {
			gone.entrySet().removeIf(e -> {
				if (time - e.getValue() < 4000) return false;
				for (Visit v : open) if (!v.single()) v.who.remove(e.getKey());
				return true;
			});
		}
		boolean again = true;
		while (again) {
			again = false;
			for (Visit v : open) {
				if (v.single()) for (Visit o : open) if (o != v && !o.single() && o.who.removeAll(v.who)) again = true;
			}
		}
		for (Visit v : open) {
			String was = v.name;
			v.rename();
			if (v.single() && !was.equals(v.name)) messages.add("§7Your viewer is probably §a" + v.name);
		}
		return messages;
	}

	// Each mid-air press waits up to 15 ticks for the server to push you up, and each push uses up one press.
	// The first jump never counts.
	static void airTick(boolean ground, boolean down, boolean flying, double rise) {
		boolean pressed = down && !wasDown;
		airClock++;
		if (ground) {
			airUsed = 0;
			airPresses.clear();
			airShow = false;
		} else {
			if (pressed || wasGround && down) airShow = true;
			if (!wasGround) {
				if (pressed) airPresses.add(airClock);
				while (!airPresses.isEmpty() && airClock - airPresses.peek() > 15) airPresses.poll();
				// without a push, gravity decides the next speed, so anything clearly faster is a push
				double limit = flying ? lastRise + 0.35 : (lastRise - 0.08) * 0.98 + 0.05;
				if (!airPresses.isEmpty() && rise > 0.1 && rise > limit) {
					airPresses.poll();
					airUsed++;
				}
			}
		}
		wasGround = ground;
		wasDown = down;
		lastRise = rise;
	}

	private static final int MAX_AIR_JUMPS = 16; // the most Merge MC allows
	private static long airPreview; // shows an example while you adjust it

	private static void drawAirJumps(GuiGraphicsExtractor g, boolean preview) {
		if (config.airJumps == 0 || !preview && !airShow) return;
		Minecraft client = Minecraft.getInstance();
		int used = preview ? 1 : Math.min(airUsed, config.airJumps);
		String text = (used >= config.airJumps ? "§c" : used == config.airJumps - 1 ? "§e" : "§a")
				+ used + "§7/§r" + config.airJumps;
		int w = client.font.width(text);
		float scale = config.airSize / 100f;
		g.pose().pushMatrix();
		g.pose().translate(client.getWindow().getGuiScaledWidth() / 2f + config.airX,
				client.getWindow().getGuiScaledHeight() / 2f + config.airY);
		g.pose().scale(scale, scale);
		if (preview) g.fill(-w / 2 - 4, -3, w / 2 + 4, 11, 0xFF143020);
		g.text(client.font, text, -w / 2, 0, CREAM);
		g.pose().popMatrix();
	}

	private static void moveHud(int x, int y, int size) {
		var window = Minecraft.getInstance().getWindow();
		config.x = Math.max(0, Math.min(window.getGuiScaledWidth() - 20, config.x + x));
		config.y = Math.max(0, Math.min(window.getGuiScaledHeight() - 20, config.y + y));
		config.size = Math.max(50, Math.min(300, config.size + size));
		hudPreview = System.currentTimeMillis() + 3000;
	}

	private static void moveAir(int x, int y, int size) {
		var window = Minecraft.getInstance().getWindow();
		int maxX = window.getGuiScaledWidth() / 2 - 10, maxY = window.getGuiScaledHeight() / 2 - 10;
		config.airX = Math.max(-maxX, Math.min(maxX, config.airX + x));
		config.airY = Math.max(-maxY, Math.min(maxY, config.airY + y));
		config.airSize = Math.max(50, Math.min(300, config.airSize + size));
		airPreview = System.currentTimeMillis() + 3000;
	}

	private static String airLabel() {
		return "Air jumps: " + (config.airJumps == 0 ? "§cOFF" : "§e" + config.airJumps);
	}

	// The tab list already tells the game who is in spectator mode
	private static void trackSpectators(Minecraft client, List<String> lines) {
		if (client.getConnection() == null) { spectators = null; return; }
		List<String> now = new ArrayList<>();
		for (var info : client.getConnection().getOnlinePlayers()) {
			if (info.getGameMode() == GameType.SPECTATOR && !info.getProfile().id().equals(client.player.getUUID()))
				now.add(info.getProfile().name());
		}
		now.sort(String.CASE_INSENSITIVE_ORDER);
		if (config.spectators == 2 && spectators != null) {
			for (String name : now) if (!spectators.contains(name)) say("§a" + name + " §7started spectating");
		}
		if (lines != null && !atHome(lines)) clearViewers();
		else if (lines != null) {
			List<String> messages = viewerTick(findViewers(lines), spectators, now, System.currentTimeMillis());
			if (config.viewerAlert) messages.forEach(LoxMergeMCClient::say);
		}
		spectators = now;
	}

	private static List<String> spectatorLines() {
		List<String> lines = new ArrayList<>();
		if (config.viewerAlert && viewerCount > 0) {
			lines.add("§a§lViewing my island: §r" + viewerCount);
			for (Visit v : open.subList(0, Math.min(5, open.size()))) lines.add("§r" + v.name + (v.single() ? "§7? " : " §7")
					+ duration((System.currentTimeMillis() - v.start) / 1000));
		}
		if (config.spectators == 0 || spectators == null || spectators.isEmpty()) return lines;
		lines.add("§a§lSpectators §7(" + spectators.size() + ")");
		for (String name : spectators.subList(0, Math.min(6, spectators.size()))) lines.add("§7" + name);
		if (spectators.size() > 6) lines.add("§8+" + (spectators.size() - 6) + " more");
		return lines;
	}

	// "Sold 64 items for $640.00."
	static void readSale(String text) {
		Matcher m = SOLD.matcher(text.replaceAll("§.", ""));
		if (!m.find()) return;
		double items = amount(m.group(1)), money = amount(m.group(2));
		if (items < 0 || money < 0) return;
		if (sessionStart == 0) sessionStart = System.currentTimeMillis();
		soldItems += items;
		soldMoney += money;
		lastSale = money;
		sales++;
	}

	private static void resetSession() {
		balance = -1;
		soldMoney = soldItems = lastSale = 0;
		sales = 0;
		sessionStart = System.currentTimeMillis();
	}

	private static String signed(double n) { return (n < 0 ? "§c-" : "§a+") + money(Math.abs(n)); }

	private static double num(JsonObject o, String key) {
		JsonElement value = o.get(key);
		return value == null || value.isJsonNull() ? 0 : value.getAsDouble();
	}

	private static double change(double now, JsonObject o, String key) {
		double old = num(o, key);
		return old == 0 ? 0 : (now - old) / old * 100;
	}

	// Chat alert when a HUD item moves by your chosen percentage
	private static void alerts(Minecraft client) {
		config.targets.entrySet().removeIf(t -> {
			Price p = sellPrices.get(t.getKey());
			if (p == null || p.price() < t.getValue()) return false;
			say("§a§lSELL §r" + name(t.getKey()) + " §7hit your target: §e" + money(p.price()), 15_000);
			return true;
		});
		for (String id : config.hud) {
			Price p = sellPrices.get(id);
			if (p == null) continue;
			double base = config.base.computeIfAbsent(id, k -> p.price());
			double moved = base == 0 ? 0 : (p.price() - base) / base * 100;
			if (config.alert > 0 && Math.abs(moved) >= config.alert) {
				say("§r" + name(id) + " " + percent(moved) + " §7now §e" + money(p.price()));
				config.base.put(id, p.price());
			}
		}
		save();
	}

	private static long hudPreview;

	private static void drawHud(GuiGraphicsExtractor g, boolean preview) {
		Minecraft client = Minecraft.getInstance();
		List<String> watchers = spectatorLines();
		boolean session = config.sessionHud && balance >= 0;
		if (!preview && (!config.hudOn || config.hud.isEmpty() && !session && watchers.isEmpty())
				|| client.player == null) return;
		int bottom = 14 + config.hud.size() * 18 + (session ? 13 : 0)
				+ (watchers.isEmpty() ? 0 : watchers.size() * 10 + 4);
		int x = 0, y = 0;
		float scale = config.size / 100f;
		g.pose().pushMatrix();
		g.pose().translate(config.x, config.y);
		g.pose().scale(scale, scale);
		if (config.hudBg || preview) {
			panel(g, x, y, x + 170, y + bottom + 2, 4, 0xB0102818, 0xA03E7D4B);
			brackets(g, x, y, x + 170, y + bottom + 2, 9, LASER);
		}
		g.text(client.font, "§a§lFarm Watch", x + 6, y + 3, CREAM);
		int row = y + 14;
		for (String id : config.hud) {
			Price p = prices.get(id);
			g.item(stack(id), x + 4, row);
			if (p != null) g.text(client.font, "§e" + money(p.price()) + "  " + percent(p.d1()),
					x + 24, row + 4, CREAM);
			row += 18;
		}
		if (session) g.text(client.font, "§7Sold §a" + money(soldMoney),
				x + 6, row + 2, CREAM);
		int line = row + (session ? 13 : 0) + 3;
		for (String text : watchers) {
			g.text(client.font, text, x + 6, line, CREAM);
			line += 10;
		}
		g.pose().popMatrix();
	}

	private static ItemStack stack(String id) {
		return STACKS.computeIfAbsent(id, k -> {
			try {
				return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(baseId(k))));
			} catch (Exception e) {
				return ItemStack.EMPTY;
			}
		});
	}

	// Some entries may carry extra text after the item ID
	private static String baseId(String id) {
		return id.replaceFirst("[^a-z0-9_:./-].*$", "");
	}

	private static String name(String id) {
		return NAMES.computeIfAbsent(id, k -> {
			ItemStack item = stack(k);
			String base = baseId(k), extra = k.substring(base.length());
			String name = item.isEmpty() ? base.replace("minecraft:", "") : item.getHoverName().getString();
			return extra.isEmpty() ? name : name + " " + extra;
		});
	}

	// Reads 1500, 1,500, 1.5k, 2m or 3b. Returns -1 if it isn't a number.
	static double amount(String text) {
		String t = text.toLowerCase(Locale.ROOT).replaceAll("[,$\\s]", "");
		if (!t.matches("(\\d+\\.?\\d*|\\.\\d+)[kmbt]?")) return -1;
		double times = switch (t.charAt(t.length() - 1)) { case 'k' -> 1e3; case 'm' -> 1e6; case 'b' -> 1e9; case 't' -> 1e12; default -> 1; };
		return Double.parseDouble(times == 1 ? t : t.substring(0, t.length() - 1)) * times;
	}

	private static String fullMoney(double n) {
		return String.format("$%,.2f", n) + (n >= 1e6 ? " §7(" + money(n) + ")" : "");
	}

	private static String compact(double n) {
		if (n >= 1e12) return String.format("%.2fT", n / 1e12);
		if (n >= 1e9) return String.format("%.1fB", n / 1e9);
		if (n >= 1e6) return String.format("%.1fM", n / 1e6);
		if (n >= 1e3) return String.format("%.1fK", n / 1e3);
		return String.format("%.0f", n);
	}

	private static String money(double n) {
		return "$" + (n < 1000 ? String.format("%.2f", n) : compact(n));
	}

	private static String percent(double n) {
		return (n >= 0 ? "§a" : "§c") + String.format("%+.1f%%", n);
	}

	static class PriceScreen extends Screen {
		private static final String[] SECTIONS = {"Market", "Farm", "Money", "Server", "Tools"};
		private record Page(int section, String name, int tab, boolean best) {}
		private static final Page[] PAGES = {
				new Page(0, "All items", 0, false), new Page(0, "Favorites", 1, false), new Page(0, "Farmable", 2, false),
				new Page(1, "Best to farm", 10, true), new Page(1, "Calculator", 4, false), new Page(1, "Crafting", 3, false),
				new Page(2, "Sell", 9, false), new Page(2, "Session", 5, false), new Page(2, "My prices", 10, false),
				new Page(3, "Viewers", 6, false), new Page(3, "Kick list", 16, false), new Page(3, "Baltop", 7, false),
				new Page(4, "Hacks", 12, false), new Page(4, "Blocks", 13, false), new Page(4, "Place", 15, false), new Page(4, "HUD", 14, false), new Page(4, "Macros", 8, false), new Page(4, "Settings", 11, false)};
		private static final Page[] lastPage = {PAGES[0], PAGES[3], PAGES[6], PAGES[9], PAGES[12]};
		private static String placeName = "";
		private static String blockName = ""; // typed on the Blocks page
		private static final String[] SORTS = {"Most traded", "Price", "Gainers", "Drops", "Best to farm"};
		private static final String[] PERIODS = {"1h", "24h", "7d", "30d"};
		private static final int CRAFT = 3, CALC = 4, SESSION = 5, VIEWERS_TAB = 6, BALTOP = 7, MACROS = 8, SELL = 9, ORDERS = 10, SETTINGS = 11, HACKS = 12, BLOCKS = 13, INFO = 14, PLACE = 15, KICK_LIST = 16;
		private static String kickName = ""; // typed on the Kick list page
		private static boolean trees; // tree calculator
		private static String orderItem = "", orderPrice = ""; // what's typed in the Orders tab
		private static boolean best; // Orders tab: showing the best farms
		private boolean graph; // item page: showing the price graph
		private static int span = 1; // 0 = 24h, 1 = 7d, 2 = 30d
		private Tree treeOpen; // the tree whose crafts are listed
		private static int topMode; // Baltop: 0 money, 1 server rank, 2 recently sold, 3 easy #1s
		private static boolean easyFarm = true;
		private static boolean crops; // bone meal calculator
		private static boolean allSales; // player page: everything instead of recent sales
		private Recent lately2;
		private TopPlayer latelyWho;
		private Snapshot latelySnap;
		private static final double RECENT_MIN = 1_000_000; // hide items that made less than this in 24h
		private static boolean recentFarm; // only farmable items in Recently sold
		private String player; // whose sales are open in Baltop
		private int waiting = -1; // macro waiting for a key
		private boolean dragging;
		private final long opened = System.currentTimeMillis();
		private static final int[] sorts = {0, 0, 2, 0, 0}; // each tab remembers its own sort
		private static int tab = 0, period = 1;
		private static String query = "";
		private int scroll = 0;
		private String selected;
		private List<Price> cached;
		private List<Craft> cachedCrafts, craftsFrom;
		private Map<String, Price> cachedFrom;

		PriceScreen() { super(Component.literal("Merge MC Prices")); }

		private record Btn(String label, int x, int y, int w, boolean on, boolean off, Runnable action) {
			boolean over(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + 18; }
		}
		private final List<Btn> buttons = new ArrayList<>();

		private void button(String label, int x, int y, int w, Runnable action) {
			buttons.add(new Btn(label, x, y, w, false, false, action));
		}

		private interface Mover { void move(int x, int y, int size); }

		private static String onOff(boolean on) { return on ? "§aON" : "§cOFF"; }

		// The same position and size controls for the HUD and the air jump text
		private void moveCard(int x, Mover mover, Runnable reset) {
			button("↑", x + 26, 63, 18, () -> mover.move(0, -5, 0));
			button("←", x + 6, 83, 18, () -> mover.move(-5, 0, 0));
			button("→", x + 46, 83, 18, () -> mover.move(5, 0, 0));
			button("↓", x + 26, 103, 18, () -> mover.move(0, 5, 0));
			button("-", x + 82, 73, 18, () -> mover.move(0, 0, -10));
			button("+", x + 160, 73, 18, () -> mover.move(0, 0, 10));
			button("Reset", x + 82, 103, 96, () -> { reset.run(); mover.move(0, 0, 0); });
		}

		private void drawMoveCard(GuiGraphicsExtractor g, int x, String title, String note, int size) {
			panel(g, x - 2, 45, x + 188, 130, 5, GLASS, EDGE);
			brackets(g, x - 2, 45, x + 188, 130, 10, GREEN);
			g.fill(x + 4, 59, x + 182, 60, 0x603E7D4B);
			g.text(font, "§l" + title, x + 5, 49, CREAM);
			g.text(font, "§7" + note, x + 182 - font.width(note), 49, CREAM);
			g.fill(x + 26, 83, x + 44, 101, 0xFF26502F); // middle of the arrows
			g.fill(x + 32, 89, x + 38, 95, GREEN);
			g.text(font, "§7Size", x + 82, 63, CREAM);
			String percent = size + "%";
			g.text(font, percent, x + 130 - font.width(percent) / 2, 78, CREAM);
			g.fill(x + 82, 95, x + 178, 99, 0xFF26502F);
			g.fill(x + 82, 95, x + 82 + 96 * (size - 50) / 250, 99, GREEN);
		}

		private static Page page() {
			for (Page p : PAGES) if (p.tab() == tab && (tab != ORDERS || p.best() == best)) return p;
			return PAGES[0];
		}

		private void open(Page p) {
			tab = p.tab();
			best = p.best();
			graph = false;
			selected = null;
			player = null;
			waiting = -1;
			scroll = 0;
			query = "";
			cached = null;
			cachedCrafts = null;
		}

		// The five sections along the top, and the pages of this section under them
		private void navigation(int left) {
			Page here = page();
			lastPage[here.section()] = here;
			for (int i = 0; i < SECTIONS.length; i++) {
				int s = i;
				buttons.add(new Btn(SECTIONS[i], left + 26 + i * 59, 3, 57, here.section() == i, false, () -> open(lastPage[s])));
			}
			int x = left;
			for (Page p : PAGES) {
				if (p.section() != here.section()) continue;
				int w = font.width(p.name()) + 16;
				buttons.add(new Btn(p.name(), x, 23, w, p == here, false, () -> open(p)));
				x += w + 2;
			}
		}

		private void drawButtons(GuiGraphicsExtractor g, int mouseX, int mouseY) {
			for (Btn b : List.copyOf(buttons)) {
				boolean hover = b.over(mouseX, mouseY);
				int x = b.x(), y = b.y(), r = x + b.w();
				boolean nav = y == 3, chip = y == 23, light = !nav && !chip && !b.on() && !b.off();
				if (chip) { // page names: plain text, a green pill on the one you are on
					if (b.on() || hover) g.fill(x + 1, y + 1, r - 1, y + 16, b.on() ? 0xFF2C6E3A : 0x403E7D4B);
					g.text(font, b.on() ? b.label() : "§7" + b.label(), x + (b.w() - font.width(b.label())) / 2, y + 5, CREAM);
					continue;
				}
				g.fill(x + 1, y, r - 1, y + 18, hover ? LASER : b.off() ? 0xFF7C3732 : EDGE);
				g.fill(x, y + 1, r, y + 17, hover ? LASER : b.off() ? 0xFF7C3732 : EDGE);
				if (b.off()) g.fillGradient(x + 1, y + 1, r - 1, y + 17, 0xFFB05A52, 0xFF7E3A35);
				else if (b.on()) g.fillGradient(x + 1, y + 1, r - 1, y + 17, 0xFF57AD66, 0xFF2C6E3A);
				else if (nav) g.fillGradient(x + 1, y + 1, r - 1, y + 17, 0xFF1D452A, 0xFF10291A);
				else g.fillGradient(x + 1, y + 1, r - 1, y + 17, 0xFFFFF7E2, hover ? 0xFFFFEFC8 : 0xFFE3D2A5);
				if (nav && b.on()) g.fill(x + 3, y + 15, r - 3, y + 16, LASER);
				if (hover && config.effects) brackets(g, x - 2, y - 2, r + 2, y + 20, 5, fade(LASER, 0.4 + 0.6 * pulse(120)));
				// darker versions of the label colors, so they read well on cream
				String text = !light ? b.label() : b.label().replace("§a", "§2").replace("§c", "§4")
						.replace("§e", "§6").replace("§7", "§r");
				if (!nav) text = clip(text, b.w() - 2);
				g.text(font, text, x + (b.w() - font.width(text)) / 2 + 1, y + 4, light ? 0xFF1C3B24 : CREAM, !light);
			}
			if (selected == null && tab == SETTINGS) { // air jump bar, 0 to 16
				int x = width / 2 - 190;
				g.text(font, airLabel(), x, 200, CREAM);
				for (int i = 0; i <= MAX_AIR_JUMPS; i++) {
					int box = x + 91 + i * 17;
					g.fill(box, 199, box + 16, 209, i == 0 ? 0xFF26502F : i <= config.airJumps ? GREEN : 0xFF1D452A);
					if (i == 0) g.text(font, config.airJumps == 0 ? "§c0" : "0", box + 6, 200, CREAM);
				}
			}
		}

		private static void toggle(Set<String> set, String id) {
			if (!set.remove(id)) set.add(id);
		}

		@Override
		protected void init() {
			int left = width / 2 - 190;
			buttons.clear();
			navigation(left);
			if (selected != null) {
				String id = selected;
				button("§7< Back", left, 46, 50, () -> { if (graph) graph = false; else selected = null; });
				if (graph) {
					for (int i = 0; i < 3; i++) {
						int which = i;
						buttons.add(new Btn(new String[] {"24h", "7d", "30d"}[i], left + 260 + i * 41, 46, 39, span == i, false, () -> span = which));
					}
					return;
				}
				buttons.add(new Btn("§aGraph", left + 320, 72, 60, false, false, () -> graph = true));
				button(config.favorites.contains(id) ? "§6★ Unfavorite" : "§6☆ Favorite",
						left + 54, 46, 96, () -> toggle(config.favorites, id));
				button(config.hud.contains(id) ? "§cRemove from HUD" : "§aAdd to HUD",
						left + 154, 46, 118, () -> {
							if (config.hud.remove(id)) config.base.remove(id);
							else if (config.hud.size() < 10) config.hud.add(id);
						});
				button("§aCalculate", left + 276, 46, 104,
						() -> { config.calcItem = id; selected = null; query = ""; tab = CALC; });
				Double target = config.targets.get(id);
				field(target == null ? "" : String.format(Locale.ROOT, "%.2f", target), left + 200, 108, 120, text -> {
					double t = amount(text);
					if (t > 0) config.targets.put(id, t); else config.targets.remove(id);
				});
			} else if (tab == CALC && crops) {
				button("§7< Back", left, 46, 50, () -> { crops = false; scroll = 0; });
				button("Fortune: " + (config.fortune ? "§aIII" : "§cOFF"), left + 54, 46, 84, () -> config.fortune ^= true);
				button("Sell: §a" + (config.craftLogs ? "Crafted" : "Raw"), left + 142, 46, 84, () -> config.craftLogs ^= true);
				field(config.boneMeal, left + 310, 46, 70, text -> config.boneMeal = text);
			} else if (tab == CALC && trees) {
				button("§7< Back", left, 46, 50, () -> { if (treeOpen == null) trees = false; treeOpen = null; scroll = 0; });
				if (treeOpen != null) return;
				button("Leaves: §a" + (config.shears ? "Shears" : "Break"), left + 54, 46, 94, () -> config.shears ^= true);
				button("Logs: §a" + (config.craftLogs ? "Crafted" : "Raw"), left + 152, 46, 90, () -> config.craftLogs ^= true);
				field(config.treesPerHour, left + 310, 46, 70, text -> config.treesPerHour = text);
			} else if (tab == BALTOP) {
				if (player != null) {
					button("§7< Back", left, 46, 50, () -> { player = null; scroll = 0; });
					button("Show: §a" + (allSales ? "All" : "Recent"), left + 294, 46, 86, () -> { allSales ^= true; scroll = 0; });
				}
				else {
					searchBox(left, topMode >= 2 ? 118 : 190);
					if (topMode == 2) buttons.add(new Btn("Farmable only", left + 122, 46, 102, recentFarm, !recentFarm,
							() -> { recentFarm ^= true; scroll = 0; }));
					else if (topMode == 3) buttons.add(new Btn("Farmable only", left + 122, 46, 102, easyFarm, !easyFarm,
							() -> { easyFarm ^= true; scroll = 0; }));
					else button("Me", left + 194, 46, 30, () -> {
							var me = Minecraft.getInstance().player;
							String name = me == null ? "" : me.getScoreboardName();
							if (ranked.stream().anyMatch(p -> p.name().equals(name))) { player = name; scroll = 0; }
							else say("§7You aren't in the server rankings yet.");
						});
					button("Show: §a" + new String[] {"Most money", "Server rank", "Recently sold", "Easy #1 spots"}[topMode], left + 228, 46, 152,
							() -> { topMode = (topMode + 1) % 4; scroll = 0; query = ""; });
				}
			} else if (tab == MACROS) {
				for (int i = 0; i < MACRO_COUNT; i++) {
					int m = i, y = 66 + i * 20;
					field(config.macros[i] == null ? "" : config.macros[i], left + 14, y, 190, text -> config.macros[m] = text);
					button(waiting == i ? "§aPress a key" : macroKeys[i].isUnbound() ? "§7Set key"
							: "§a" + macroKeys[i].getTranslatedKeyMessage().getString(), left + 210, y, 84, () -> waiting = waiting == m ? -1 : m);
					button("Test", left + 298, y, 34, () -> runMacro(Minecraft.getInstance(), m));
					button("§cClear", left + 336, y, 44, () -> {
						config.macros[m] = "";
						setMacroKey(m, InputConstants.UNKNOWN);
					});
				}
			} else if (tab == CALC && config.calcItem != null) {
				button("Trees", left + 200, 46, 42, () -> { trees = true; scroll = 0; });
				button("Crops", left + 245, 46, 42, () -> { crops = true; scroll = 0; });
				button("Change item", left + 290, 46, 90, () -> { config.calcItem = null; scroll = 0; });
				field(config.have, left, 86, 186, text -> config.have = text);
				field(config.perHour, left + 194, 86, 186, text -> config.perHour = text);
			} else if (tab == SESSION) {
				button("§cReset session", left, 184, 120, LoxMergeMCClient::resetSession);
				field(config.goal, left + 190, 184, 110, text -> { config.goal = text; config.goalDone = false; });
			} else if (tab == VIEWERS_TAB) {
				button("§cClear log", left, 46, 80, () -> { config.visits.clear(); scroll = 0; });
			} else if (tab == SELL) {
				scroll = Math.min(scroll, Math.max(0, size() - rows()));
			} else if (tab == ORDERS && best) {
				button("Fortune: " + (config.fortune ? "§aIII" : "§cOFF"), left + 54, 46, 84, () -> config.fortune ^= true);
				button("Sell: §a" + (config.craftLogs ? "Crafted" : "Raw"), left + 142, 46, 84, () -> config.craftLogs ^= true);
			} else if (tab == ORDERS) {
				field(plain(config.mine.get("minecraft:bone")), left + 90, 66, 80, text -> setMyPrice("minecraft:bone", amount(text)));
				field(plain(config.mine.get("minecraft:bone_meal")), left + 90, 88, 80, text -> setMyPrice("minecraft:bone_meal", amount(text)));
				field(orderItem, left, 132, 170, text -> orderItem = text);
				field(orderPrice, left + 176, 132, 80, text -> orderPrice = text);
				button("§aAdd price", left + 262, 132, 70, () -> {
					String id = findItem(orderItem);
					double each = amount(orderPrice);
					if (id == null || each <= 0) { say("§7Type an item name and a price first."); return; }
					setMyPrice(id, each);
					orderItem = orderPrice = "";
				});
				List<String> others = otherPrices();
				for (int i = 0; i < others.size() && 160 + i * 20 + 18 <= height - 18; i++) {
					String id = others.get(i);
					button("§cRemove", left + 320, 160 + i * 20, 60, () -> setMyPrice(id, 0));
				}
			} else if (tab == SETTINGS) {
				moveCard(left, LoxMergeMCClient::moveHud, () -> { config.x = config.y = 4; config.size = 100; });
				moveCard(left + 194, LoxMergeMCClient::moveAir, () -> { config.airX = 0; config.airY = 20; config.airSize = 100; });
				int a = left - 2, b = left + 126, c = left + 254;
				button("HUD: " + onOff(config.hudOn), a, 136, 126, () -> config.hudOn ^= true);
				button("HUD background: " + onOff(config.hudBg), b, 136, 126, () -> config.hudBg ^= true);
				button("Session on HUD: " + onOff(config.sessionHud), c, 136, 128, () -> config.sessionHud ^= true);
				button("Price tooltips: " + onOff(config.tooltips), a, 156, 126, () -> config.tooltips ^= true);
				button("Chest value: " + onOff(config.chestValue), b, 156, 126, () -> config.chestValue ^= true);
				button("Effects: " + onOff(config.effects), c + 60, 156, 68, () -> config.effects ^= true);
				button("Alert " + (config.alert == 0 ? "§cOFF" : "§a" + config.alert + "%"), c, 156, 58,
						() -> config.alert = switch (config.alert) { case 0 -> 2; case 2 -> 5; case 5 -> 10; case 10 -> 25; default -> 0; });
				button("Spectators: " + switch (config.spectators) { case 0 -> "§cOFF"; case 1 -> "§aList"; default -> "§a+ alerts"; },
						a, 176, 126, () -> config.spectators = (config.spectators + 1) % 3);
				button("Island viewers: " + onOff(config.viewerAlert), b, 176, 126, () -> config.viewerAlert ^= true);
				button("Test alert", c, 176, 63, () -> say("§aTest alert! §7This is what they look like."));
				button("§cClear HUD", c + 65, 176, 63, () -> { config.hud.clear(); config.base.clear(); });
				button("Auto reconnect: " + onOff(config.autoReconnect), a, 216, 126, () -> config.autoReconnect ^= true);
			} else if (tab == HACKS) {
				Minecraft mc = Minecraft.getInstance();
				button("Start freecam", left + 216, 49, 160, () -> { onClose(); toggleFreecam(mc); });
				button("Corner 1", left + 216, 80, 52, () -> corner(mc, 1));
				button("Corner 2", left + 270, 80, 52, () -> corner(mc, 2));
				button(boxing ? "§cStop" : "§aStart", left + 324, 80, 52, () -> {
					if (boxing) stopMiner(mc, "§7Box miner §cOFF");
					else { onClose(); startMiner(mc); }
				});
				buttons.add(new Btn(config.autoWalk ? "ON" : "OFF", left + 314, 173, 62, config.autoWalk, !config.autoWalk,
						() -> nuker("walk")));
				buttons.add(new Btn(scaffold ? "ON" : "OFF", left + 314, 204, 62, scaffold, !scaffold,
						() -> { onClose(); toggleScaffold(mc); }));
				field(config.sellItems, left + 216, 111, 94, text -> config.sellItems = text);
				buttons.add(new Btn(autoSell ? "ON" : "OFF", left + 314, 111, 62, autoSell, !autoSell, () -> setAutoSell(!autoSell)));
				button("Kick now", left + 216, 142, 78, () -> { onClose(); kickViewers(mc); });
				buttons.add(new Btn("Auto " + (config.autoKick ? "ON" : "OFF"), left + 298, 142, 78, config.autoKick, !config.autoKick,
						() -> config.autoKick ^= true));
			} else if (tab == KICK_LIST) {
				buttons.add(new Btn("Auto " + (config.autoKick ? "ON" : "OFF"), left, 46, 92, config.autoKick, !config.autoKick,
						() -> config.autoKick ^= true));
				String[] modes = {"Everyone", "Whitelist", "Blacklist"};
				for (int i = 0; i < 3; i++) {
					int mode = i;
					buttons.add(new Btn(modes[i], left + 96 + i * 96, 46, 92, config.kickMode == i, false, () -> kickMode(mode)));
				}
				if (config.kickMode != 0) {
					int mode = config.kickMode;
					Set<String> list = mode == 1 ? config.friends : config.banned;
					field(kickName, left, 80, 250, text -> kickName = text);
					button("§aAdd name", left + 256, 80, 124, () -> { addKickName(mode, kickName); kickName = ""; });
					int i = 0;
					for (String name : list) {
						if (i == 9) break;
						button(name + " §cx", left + i % 3 * 128, 102 + i / 3 * 20, 124, () -> removeKickName(name));
						i++;
					}
					int j = 0;
					for (String name : onlineNames()) {
						if (j == 9) break;
						if (listed(list, name)) continue;
						button("§a+ §r" + name, left + j % 3 * 128, 178 + j / 3 * 20, 124, () -> addKickName(mode, name));
						j++;
					}
				}
			} else if (tab == INFO) {
				toggle("Info HUD", config.infoHud, left, 46, 186, () -> config.infoHud ^= true);
				String[] corners = {"top left", "top right", "bottom left", "bottom right"};
				button("Corner: §a" + corners[config.hudCorner & 3], left + 194, 46, 186, () -> config.hudCorner = (config.hudCorner + 1) & 3);
				toggle("Coordinates", config.hudCoords, left, 80, 124, () -> config.hudCoords ^= true);
				toggle("Chunk", config.hudChunk, left + 128, 80, 124, () -> config.hudChunk ^= true);
				toggle("Facing", config.hudFacing, left + 256, 80, 124, () -> config.hudFacing ^= true);
				toggle("Biome", config.hudBiome, left, 100, 124, () -> config.hudBiome ^= true);
				toggle("Light level", config.hudLight, left + 128, 100, 124, () -> config.hudLight ^= true);
				toggle("FPS", config.hudFps, left + 256, 100, 124, () -> config.hudFps ^= true);
				toggle("Chunk borders", config.chunkBorders, left, 138, 186, () -> config.chunkBorders ^= true);
				toggle("Light spots", config.lightSpots, left + 194, 138, 186, () -> config.lightSpots ^= true);
				toggle("Shulker preview", config.boxPreview, left, 176, 186, () -> config.boxPreview ^= true);
				toggle("Fast XP repair", config.fastXp, left + 194, 176, 186, () -> config.fastXp ^= true);
			} else if (tab == PLACE) {
				button("Corner 1", left, 46, 92, () -> fillCorner(Minecraft.getInstance(), 1));
				button("Corner 2", left + 96, 46, 92, () -> fillCorner(Minecraft.getInstance(), 2));
				button(boxFilling ? "§cStop" : "§aStart", left + 192, 46, 92, () -> { toggleFill(Minecraft.getInstance()); if (boxFilling) onClose(); });
				button("Clear", left + 288, 46, 92, () -> placeCommand("clear"));
				field(placeName, left, 96, 250, text -> placeName = text);
				button("§aAdd block", left + 256, 96, 124, () -> {
					String id = findBlock(placeName);
					if (id == null) { say("§7Type a block name, like stone or oak log."); return; }
					config.placeList.add(id);
					placeName = "";
					save();
				});
				int i = 0;
				for (String id : config.placeList) {
					if (i == 12) break;
					button(shortName(id) + " §cx", left + i % 3 * 128, 122 + i / 3 * 20, 124, () -> { config.placeList.remove(id); save(); });
					i++;
				}
				button("Place speed: §ax" + config.placeSpeed, left, 216, 186, () -> nextPlaceSpeed());
			} else if (tab == BLOCKS) {
				String[] modes = {"All blocks", "Only whitelist", "All but blacklist"};
				for (int i = 0; i < modes.length; i++) {
					int mode = i;
					buttons.add(new Btn(modes[i], left + i * 128, 46, 124, config.minerMode == i, false, () -> config.minerMode = mode));
				}
				button("Miner speed: §ax" + config.minerSpeed, left, 216, 186, () -> nextSpeed());
				buttons.add(new Btn("Break chests: " + (config.minerContainers ? "ON" : "OFF"), left + 194, 216, 186,
						config.minerContainers, !config.minerContainers, () -> toggleContainers()));
				if (config.minerMode == 0) return;
				Set<String> list = config.minerMode == 1 ? config.whitelist : config.blacklist;
				field(blockName, left, 80, 250, text -> blockName = text);
				button("§aAdd block", left + 256, 80, 124, () -> {
					String id = findBlock(blockName);
					if (id == null) { say("§7Type a block name, like stone or oak log."); return; }
					list.add(id);
					blockName = "";
				});
				int i = 0;
				for (String id : list) {
					if (i == 15) break;
					button(shortName(id) + " §cx", left + i % 3 * 128, 106 + i / 3 * 20, 124, () -> list.remove(id));
					i++;
				}
			} else {
				searchBox(left, tab == CRAFT ? 94 : tab == CALC ? 172 : 190);
				if (tab == CRAFT) {
					button("From: §a" + (config.scratch ? "Scratch" : "Cheapest"), left + 98, 46, 94,
							() -> { config.scratch ^= true; scroll = 0; });
					button("Sort: §a" + (sorts[CRAFT] == 0 ? "Best multiplier" : "Profit per item"), left + 194, 46, 116,
							() -> { sorts[CRAFT] ^= 1; scroll = 0; });
					button(config.farmCrafts ? "§aFarmable" : "§aAny items", left + 314, 46, 66,
							() -> { config.farmCrafts ^= true; scroll = 0; });
					return;
				}
				button("Sort: §a" + SORTS[sorts[tab]], left + (tab == CALC ? 176 : 194), 46, 116,
						() -> { sorts[tab] = (sorts[tab] + 1) % (tab == 2 ? 5 : 4); scroll = 0; });
				if (tab == CALC) {
					button("Trees", left + 296, 46, 40, () -> { trees = true; scroll = 0; });
					button("Crops", left + 340, 46, 40, () -> { crops = true; scroll = 0; });
				}
				else button("Over: §a" + PERIODS[period], left + 314, 46, 66,
						() -> { period = (period + 1) % 4; scroll = 0; });
			}
		}

		private void searchBox(int left, int w) {
			EditBox search = new EditBox(font, left, 46, w, 18, Component.literal("Search"));
			search.setValue(query);
			search.setResponder(text -> { query = text; scroll = 0; cached = null; cachedCrafts = null; });
			addRenderableWidget(search);
		}

		private void setMacroKey(int i, InputConstants.Key key) {
			macroKeys[i].setKey(key);
			KeyMapping.resetMapping();
			Minecraft.getInstance().options.save();
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (waiting < 0) return super.keyPressed(event);
			if (event.key() != GLFW.GLFW_KEY_ESCAPE) setMacroKey(waiting, InputConstants.getKey(event));
			waiting = -1;
			rebuildWidgets();
			return true;
		}

		private void field(String value, int x, int y, int w, java.util.function.Consumer<String> changed) {
			EditBox box = new EditBox(font, x, y, w, 18, Component.literal("Amount"));
			box.setMaxLength(200);
			box.setValue(value);
			box.setResponder(changed);
			addRenderableWidget(box);
		}

		@Override
		public void onClose() {
			save();
			super.onClose();
		}

		private static double moved(Price p) {
			return switch (period) { case 0 -> p.h1(); case 2 -> p.d7(); case 3 -> p.d30(); default -> p.d1(); };
		}

		private List<Price> visible() {
			if (cached != null && cachedFrom == prices) return cached;
			cachedFrom = prices;
			String q = query.toLowerCase(Locale.ROOT).trim();
			Comparator<Price> order = switch (sorts[Math.min(tab, CALC)]) {
				case 1 -> Comparator.comparingDouble((Price p) -> -p.price());
				case 2 -> Comparator.comparingDouble((Price p) -> -moved(p));
				case 3 -> Comparator.comparingDouble(PriceScreen::moved);
				case 4 -> Comparator.comparingDouble((Price p) -> -farmScore(p));
				default -> Comparator.comparingDouble((Price p) -> -p.paid());
			};
			cached = cachedFrom.values().stream()
					.filter(p -> p.id().contains(q.replace(' ', '_'))
							|| name(p.id()).toLowerCase(Locale.ROOT).contains(q))
					.filter(p -> tab != 1 || config.favorites.contains(p.id()))
					.filter(p -> tab != 2 || farmable(p.id()))
					.sorted(order).toList();
			return cached;
		}

		// High price, rising trend and few recent sales all raise the score
		private static double farmScore(Price p) {
			double trend = 1 + Math.max(-50, Math.min(50, p.d1())) / 100;
			return p.price() * trend / (1 + Math.log10(1 + p.sold()) / 4);
		}

		private List<Craft> visibleCrafts() {
			List<Craft> source = config.scratch ? scratch : crafts;
			if (cachedCrafts != null && craftsFrom == source) return cachedCrafts;
			craftsFrom = source;
			String q = query.toLowerCase(Locale.ROOT).trim();
			cachedCrafts = craftsFrom.stream()
					.filter(c -> !config.farmCrafts || c.farm())
					.filter(c -> (name(c.id()) + " " + materials(c)).toLowerCase(Locale.ROOT).contains(q))
					.sorted(Comparator.comparingDouble((Craft c) ->
							sorts[CRAFT] == 0 ? -c.times() : -(c.value() - c.raw()) / c.count()))
					.toList();
			return cachedCrafts;
		}

		private int size() { return tab == CALC && crops ? CROPS.size() : tab == CALC && trees ? treeOpen != null ? logCrafts(treeOpen).size() : TREES.size() : tab == BALTOP ? topSize() : tab == SELL ? stock().size() : tab == VIEWERS_TAB ? open.size() + config.visits.size() : tab == CRAFT ? visibleCrafts().size() : visible().size(); }

		private int rows() { return Math.max(1, (height - (tab == CRAFT || tab == CALC && crops ? 112 : 100)) / 18); }

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int left = width / 2 - 190;
			double boot = config.effects ? Math.min(1, (System.currentTimeMillis() - opened) / 380.0) : 1;
			boot = 1 - Math.pow(1 - boot, 3);
			g.fill(0, 0, width, height, fade(0xFF040A06, 0.82 * boot));
			int middle = height / 2, half = (int) ((height / 2 - 2) * boot);
			panel(g, left - 10, middle - half, left + 392, middle + half, Math.min(8, half), 0xF20A1C11, EDGE);
			if (boot < 1) { // start-up: the panel opens from the center
				g.fill(left - 10, middle - half, left + 392, middle - half + 2, LASER);
				g.fill(left - 10, middle + half - 2, left + 392, middle + half, LASER);
				String text = "§a§lLOX SYSTEMS ONLINE";
				g.text(font, text, (width - font.width(text)) / 2, middle - 4, CREAM);
				return;
			}
			g.fill(left - 8, 43, left + 390, 44, 0x603E7D4B); // line under the page names
			if (config.effects) {
				for (int x = left + 14; x < left + 390; x += 24) g.fill(x, 44, x + 1, height - 4, 0x0C9DFFB0);
				for (int y = 44; y < height - 4; y += 24) g.fill(left - 8, y, left + 390, y + 1, 0x0C9DFFB0);
				int sweep = 44 + (int) (System.currentTimeMillis() / 14 % Math.max(1, height - 60));
				g.fillGradient(left - 9, sweep - 12, left + 391, sweep, 0x009DFFB0, 0x169DFFB0);
				if ((width - 402) / 2 >= 74) drawCockpit(g, left);
			}
			if (config.effects) brackets(g, left - 14, 0, left + 396, height, 16, LASER);
			super.extractRenderState(g, mouseX, mouseY, delta);
			int titleX = left;
			for (int i = 0; i < 3; i++) {
				String letter = "§a§l" + "Lox".charAt(i);
				double wave = Math.sin(System.currentTimeMillis() / 220.0 - i * 0.9);
				g.text(font, letter, titleX, 9 - (int) Math.round(Math.max(0, wave) * 2), CREAM);
				titleX += font.width(letter);
			}
			if (!status.startsWith("Updated")) g.text(font, "§7" + status, left + 378 - font.width(status), 28, CREAM);
			long next = Math.max(0, (600_000 - (System.currentTimeMillis() - lastFetch)) / 1000);
			String live = String.format("§7%d:%02d", next / 60, next % 60);
			g.text(font, live, left + 378 - font.width(live), 9, CREAM);
			g.fill(left + 382, 10, left + 387, 15, fade(LASER, config.effects ? 0.25 + 0.75 * pulse(300) : 1));
			Price detail = selected == null ? null : prices.get(selected);
			if (detail != null && graph) drawGraph(g, mouseX, detail, left);
			else if (detail != null) drawDetail(g, detail, left);
			else if (tab == CALC && crops) drawCrops(g, mouseX, mouseY, left);
			else if (tab == CALC && trees && treeOpen != null) drawTree(g, mouseX, mouseY, left);
			else if (tab == CALC && trees) drawTrees(g, mouseX, mouseY, left);
			else if (tab == CALC && config.calcItem != null) drawCalculator(g, left);
			else if (tab == SELL) drawSell(g, mouseX, mouseY, left);
			else if (tab == BALTOP && player == null && topMode == 3) drawEasy(g, mouseX, mouseY, left);
			else if (tab == BALTOP) drawTop(g, mouseX, mouseY, left);
			else if (tab == MACROS) {
				g.text(font, "§7Press the key in game to run the command. The / is added for you.", left, 50, CREAM);
				for (int i = 0; i < MACRO_COUNT; i++) g.text(font, "§a/", left + 4, 71 + i * 20, CREAM);
			}
			else if (tab == CRAFT) drawCrafts(g, mouseX, mouseY, left);
			else if (tab == SESSION) drawSession(g, left);
			else if (tab == VIEWERS_TAB) drawVisits(g, left);
			else if (tab == ORDERS && best) drawBest(g, mouseX, mouseY, left);
			else if (tab == ORDERS) drawOrders(g, left);
			else if (tab == HACKS) drawHackPage(g, left);
			else if (tab == BLOCKS) drawBlockPage(g, left);
			else if (tab == INFO) drawInfoPage(g, left);
			else if (tab == KICK_LIST) drawKickPage(g, left);
			else if (tab == PLACE) drawPlacePage(g, left);
			else if (tab == SETTINGS) {
				drawMoveCard(g, left, "Farm Watch HUD", config.hud.size() + "/10 items", config.size);
				drawMoveCard(g, left + 194, "Air jump text", "max " + config.airJumps, config.airSize);
			} else drawList(g, mouseX, mouseY, left);
			drawButtons(g, mouseX, mouseY);
			if (tab == SETTINGS && System.currentTimeMillis() < hudPreview) drawHud(g, true);
			if (tab == SETTINGS && System.currentTimeMillis() < airPreview) drawAirJumps(g, true);
			drawNotices(g);
		}

		private void toggle(String name, boolean on, int x, int y, int w, Runnable flip) {
			buttons.add(new Btn(name + (on ? ": ON" : ": OFF"), x, y, w, on, !on, () -> { flip.run(); save(); }));
		}

		private void drawInfoPage(GuiGraphicsExtractor g, int left) {
			g.text(font, "§a§lOn the info HUD", left, 69, CREAM);
			g.text(font, "§a§lIn the world", left, 127, CREAM);
			g.text(font, "§a§lIn your inventory", left, 165, CREAM);
			g.text(font, "§7Red X = dark floor where monsters can spawn", left, 200, CREAM);
			g.text(font, "§7Point at a shulker box to see inside it", left, 212, CREAM);
			g.text(font, "§7Fast XP: bottles in off hand, damaged tool in main hand", left, 224, CREAM);
		}

		// Everyone else online, spectators first
		private static List<String> onlineNames() {
			Minecraft client = Minecraft.getInstance();
			List<String> names = new ArrayList<>(), rest = new ArrayList<>();
			if (client.getConnection() == null || client.player == null) return names;
			for (var info : client.getConnection().getOnlinePlayers()) {
				if (info.getProfile().id().equals(client.player.getUUID())) continue;
				(info.getGameMode() == GameType.SPECTATOR ? names : rest).add(info.getProfile().name());
			}
			names.sort(String.CASE_INSENSITIVE_ORDER);
			rest.sort(String.CASE_INSENSITIVE_ORDER);
			names.addAll(rest);
			return names;
		}

		private void drawKickPage(GuiGraphicsExtractor g, int left) {
			if (config.kickMode == 0) {
				g.text(font, "§7Auto kick removes anyone who views your island.", left + 4, 76, CREAM);
				g.text(font, "§7Pick Whitelist or Blacklist to choose who.", left + 4, 90, CREAM);
				return;
			}
			Set<String> list = config.kickMode == 1 ? config.friends : config.banned;
			g.text(font, config.kickMode == 1 ? "§aWhitelist: §7only these can view without a kick"
					: "§cBlacklist: §7only these get kicked", left, 68, CREAM);
			if (list.isEmpty()) g.text(font, config.kickMode == 1 ? "§eEmpty, so everyone gets kicked."
					: "§eEmpty, so nobody gets kicked.", left + 4, 108, CREAM);
			else if (list.size() > 9) g.text(font, "§7+" + (list.size() - 9) + " more, see /loxkick list", left + 196, 167, CREAM);
			g.text(font, "§7Click to add:", left, 167, CREAM);
		}

		private void drawPlacePage(GuiGraphicsExtractor g, int left) {
			String box = fill1 == null || fill2 == null ? "§7Look at a block and press Corner 1, then Corner 2"
					: boxFilling ? checkStep > 0 ? "§aDouble checking..." : "§aPlacing, " + fillLeft + " to go" : "§aBox " + fillSize() + " ready";
			g.text(font, box, left, 68, CREAM);
			g.text(font, "§a§lWhitelist §7(only these get placed)", left, 84, CREAM);
			if (config.placeList.isEmpty()) g.text(font, "§eAdd a block to start.", left + 4, 126, CREAM);
		}

		private void drawBlockPage(GuiGraphicsExtractor g, int left) {
			if (config.minerMode == 0) {
				g.text(font, "§7The box miner mines every block in your box.", left + 4, 76, CREAM);
				g.text(font, "§7Pick a whitelist or blacklist above to choose.", left + 4, 90, CREAM);
				g.text(font, "§7In game: look at a block, then type", left + 4, 112, CREAM);
				g.text(font, "§a/loxnuker whitelist §7or §a/loxnuker blacklist", left + 4, 126, CREAM);
				return;
			}
			Set<String> list = config.minerMode == 1 ? config.whitelist : config.blacklist;
			g.text(font, "§7Type a block name, then Add:", left, 68, CREAM);
			if (list.isEmpty()) g.text(font, config.minerMode == 1 ? "§eThe whitelist is empty, so nothing gets mined."
					: "§7Nothing is blacklisted yet.", left + 4, 110, CREAM);
			else if (list.size() > 15) g.text(font, "§7+" + (list.size() - 15) + " more, see /loxnuker list", left + 196, 206, CREAM);
		}

		private void drawHackPage(GuiGraphicsExtractor g, int left) {
			String box = pos1 == null && pos2 == null ? "Or type /loxnuker pos1 and pos2"
					: pos1 == null || pos2 == null ? "One corner set, set the other"
					: boxing ? "Mining, " + toMine + " blocks left" : "Box " + boxSize() + " ready";
			String[][] rows = {{"Freecam", "Fly your view, place and break blocks"}, {"Box miner", box},
					{"Auto sell", "Sells these items when full"}, {"Kick viewers", "Does /roll then /is"}, {"Auto walk", "Box miner walks to far blocks"}, {"Scaffold", "Blocks in off hand, tool in hand"}};
			for (int i = 0; i < rows.length; i++) {
				int y = 46 + i * 31;
				g.fill(left - 2, y, left + 382, y + 29, 0x18FFF1D0);
				g.text(font, "§a§l" + rows[i][0], left + 6, y + 5, CREAM);
				g.text(font, "§7" + rows[i][1], left + 6, y + 17, CREAM);
			}
		}

		private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			g.text(font, tab == CALC ? "§aClick an item to use" : "§aItem", left + 20, 70, CREAM);
			g.text(font, "§aPrice", left + 160, 70, CREAM);
			g.text(font, "§a1h", left + 218, 70, CREAM);
			g.text(font, "§a24h", left + 270, 70, CREAM);
			g.text(font, "§a7d", left + 326, 70, CREAM);
			List<Price> list = visible();
			if (list.isEmpty()) g.text(font, tab == 1 && query.isEmpty()
					? "§7No favorites yet. Right-click any item to add it." : "§7No items found.", left, 86, CREAM);
			scrollBar(g, left, list.size());
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				Price p = list.get(scroll + i);
				int y = 82 + i * 18;
				if (y + 18 > height - 4) break;
				boolean hover = mouseY >= y && mouseY < y + 18 && mouseX >= left && mouseX < left + 380;
				rowLook(g, i, left, y, hover);
				g.item(stack(p.id()), left, y);
				String star = config.favorites.contains(p.id()) ? "§6★ §r" : "";
				g.text(font, star + clip(name(p.id()), 128), left + 20, y + 5, CREAM);
				g.text(font, (myPrice(p.id()) == null ? "§e" : "§b") + money(p.price()), left + 160, y + 5, CREAM);
				g.text(font, percent(p.h1()), left + 218, y + 5, CREAM);
				g.text(font, percent(p.d1()), left + 270, y + 5, CREAM);
				g.text(font, percent(p.d7()), left + 326, y + 5, CREAM);
			}
		}

		private void scrollBar(GuiGraphicsExtractor g, int left, int size) {
			if (size <= rows()) return;
			int track = rows() * 18, bar = Math.max(12, track * rows() / size);
			int top = 82 + (track - bar) * Math.min(scroll, size - rows()) / (size - rows());
			g.fill(left + 384, 82, left + 388, 82 + track, 0xFF14301C);
			g.fill(left + 384, top, left + 388, top + bar, dragging ? CREAM : GREEN);
		}

		private static String madeFrom(Craft c) {
			return materials(c) + " §a->§r " + c.count() + " " + name(c.id()) + " §7for §e" + money(c.raw() / c.count()) + " §7each";
		}

		// Draws one way to craft an item and returns where the next part can go
		private int drawRoute(GuiGraphicsExtractor g, String title, Craft c, int x, int y) {
			List<String> lines = new ArrayList<>(List.of("§a§l" + title));
			if (c == null) lines.add("§7No profitable craft");
			else {
				lines.addAll(wrap(steps(c), 184));
				lines.addAll(wrap("§7" + materials(c) + " makes §r" + c.count(), 184));
				lines.addAll(wrap("§7Costs §e" + money(c.raw() / c.count()) + "§7, profit §a"
						+ money((c.value() - c.raw()) / c.count()) + " §7each", 184));
			}
			for (String line : lines) {
				if (y > height - 14) break;
				g.text(font, line, x, y, CREAM);
				y += 10;
			}
			return y + 5;
		}

		private void drawCrafts(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			g.text(font, "§aCraft this", left + 20, 70, CREAM);
			g.text(font, "§aSells for", left + 160, 70, CREAM);
			g.text(font, "§aMaterials", left + 224, 70, CREAM);
			g.text(font, "§aProfit", left + 286, 70, CREAM);
			g.text(font, "§aTimes", left + 344, 70, CREAM);
			List<Craft> list = visibleCrafts();
			if (list.isEmpty()) g.text(font, crafts.isEmpty() ? "§7No recipes loaded yet." : "§7No crafts found.", left, 86, CREAM);
			scrollBar(g, left, list.size());
			String hint = "§7Scratch starts from basics like logs. Cheapest uses the cheapest materials.", hint2 = "§7Prices are per item. Hover a row to see both ways to make it.";
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				Craft c = list.get(scroll + i);
				int y = 82 + i * 18, n = c.count();
				boolean hover = mouseY >= y && mouseY < y + 18 && mouseX >= left && mouseX < left + 380;
				if (hover) {
					Craft basic = craftOf(scratch, c.id()), cheap = craftOf(crafts, c.id());
					hint = "§aScratch: §r" + (basic == null ? "§7no profit" : madeFrom(basic));
					hint2 = basic != null && cheap != null && basic.materials().equals(cheap.materials()) ? "§aThat's also the cheapest way."
							: "§aCheapest: §r" + (cheap == null ? "§7no profit" : madeFrom(cheap));
				}
				rowLook(g, i, left, y, hover);
				g.item(stack(c.id()), left, y);
				g.text(font, clip(name(c.id()), 136), left + 20, y + 5, CREAM);
				g.text(font, "§e" + money(c.value() / n), left + 160, y + 5, CREAM);
				g.text(font, "§7" + money(c.raw() / n), left + 224, y + 5, CREAM);
				g.text(font, "§a" + money((c.value() - c.raw()) / n), left + 286, y + 5, CREAM);
				g.text(font, "§6x" + (c.times() >= 100 ? compact(c.times()) : String.format("%.1f", c.times())), left + 344, y + 5, CREAM);
			}
			g.text(font, clip(hint, 380), left, height - 26, CREAM);
			g.text(font, clip(hint2, 380), left, height - 15, CREAM);
		}

		private static final java.time.format.DateTimeFormatter WHEN =
				java.time.format.DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.ENGLISH);

		private void drawVisits(GuiGraphicsExtractor g, int left) {
			List<Visit> all = new ArrayList<>(open);
			Collections.reverse(all);
			int here = all.size();
			all.addAll(config.visits);
			g.text(font, "§r" + all.size() + " §7visits", left + 90, 51, CREAM);
			g.text(font, "§aViewer", left + 6, 70, CREAM);
			g.text(font, "§aWhen", left + 170, 70, CREAM);
			g.text(font, "§aStayed", left + 290, 70, CREAM);
			if (all.isEmpty()) g.text(font, "§7Nobody has viewed your island yet.", left + 6, 86, CREAM);
			scrollBar(g, left, all.size());
			for (int i = 0; i < rows() && scroll + i < all.size(); i++) {
				Visit v = all.get(scroll + i);
				boolean now = scroll + i < here;
				int y = 82 + i * 18;
				g.fill(left - 2, y, left + 382, y + 17, now ? 0x507BC47F : i % 2 == 0 ? 0x28FFF1D0 : 0x10FFF1D0);
				g.text(font, clip(v.name, 158), left + 6, y + 5, CREAM);
				g.text(font, "§7" + java.time.Instant.ofEpochMilli(v.start)
						.atZone(java.time.ZoneId.systemDefault()).format(WHEN), left + 170, y + 5, CREAM);
				g.text(font, now ? "§a" + duration((System.currentTimeMillis() - v.start) / 1000) + " so far"
						: "§e" + duration(v.seconds), left + 290, y + 5, CREAM);
			}
		}

		private static String longTime(double hours) {
			if (hours >= 24 * 365) return "Over a year";
			if (hours >= 48) return String.format("About %.1f days", hours / 24);
			return hours >= 1 ? String.format("About %.1f hours", hours) : "About " + Math.max(1, Math.round(hours * 60)) + " minutes";
		}

		private void drawSession(GuiGraphicsExtractor g, int left) {
			long minutes = sessionStart == 0 ? 0 : (System.currentTimeMillis() - sessionStart) / 60_000;
			String[] lines = {"§a§lSales (exact)", "§7Money from sales:  §a" + fullMoney(soldMoney),
					"§7Items sold:  §r" + compact(soldItems) + " §7in §r" + sales + " §7sales",
					"§7Average per item:  §e" + money(soldItems == 0 ? 0 : soldMoney / soldItems),
					"§7Last sale:  §e" + fullMoney(lastSale), "§7Time:  §r" + minutes / 60 + "h " + minutes % 60 + "m",
					"§a§lBalance (rounded by the server)",
					balance < 0 ? "§7Not on your sidebar yet" : "§7Now:  §e" + money(balance) + "  §7Change:  " + signed(balance - startBalance)};
			panel(g, left, 50, left + 300, 178, 6, GLASS, EDGE);
			brackets(g, left, 50, left + 300, 178, 12, LASER);
			g.text(font, "§aMoney goal", left + 130, 189, CREAM);
			double goal = amount(config.goal);
			if (goal <= 0) g.text(font, "§7Type a goal, like 100b, to see how close you are.", left, 210, CREAM);
			else if (balance >= 0) {
				double done = Math.min(1, balance / goal);
				// how fast your balance has gone up since you joined
				double hours = sessionStart == 0 ? 0 : (System.currentTimeMillis() - sessionStart) / 3_600_000.0;
				double rate = hours < 0.05 ? 0 : (balance - startBalance) / hours;
				g.fill(left, 208, left + 300, 218, 0xFF14301C);
				g.fill(left, 208, left + (int) (300 * done), 218, GREEN);
				String time = done >= 1 ? "§aGoal reached!" : rate <= 0 ? "§7No estimate yet: your balance hasn't gone up."
						: "§r" + longTime((goal - balance) / rate) + " §7at this session's pace";
				g.text(font, "§e" + String.format("%.1f%%", done * 100) + "  " + time, left, 222, CREAM);
			}
			for (int i = 0; i < lines.length; i++) g.text(font, lines[i], left + 8, 58 + i * 13, CREAM);
		}

		// Rows light up and get target-lock corners under the mouse
		private void rowLook(GuiGraphicsExtractor g, int i, int left, int y, boolean hover) {
			g.fill(left - 2, y, left + 382, y + 17, i % 2 == 0 ? 0x20FFF1D0 : 0x0AFFF1D0);
			if (!hover) return;
			g.fill(left - 2, y, left + 382, y + 17, 0x4057AD66);
			g.fill(left - 2, y, left, y + 17, LASER);
			int out = config.effects ? (int) Math.round(pulse(110) * 2) : 0;
			brackets(g, left - 3 - out, y - 1 - out, left + 383 + out, y + 18 + out, 7, LASER);
		}

		private boolean rowBack(GuiGraphicsExtractor g, int i, int left, int mouseX, int mouseY) {
			int y = 82 + i * 18;
			boolean hover = mouseY >= y && mouseY < y + 18 && mouseX >= left && mouseX < left + 380;
			rowLook(g, i, left, y, hover);
			return hover;
		}

		private static String cropName(Crop c) { return c.name() == null ? name(c.drops().get(0).id()) : c.name(); }

		// green when you make money, red when you lose it
		private static String signed(double amount) {
			return amount < 0 ? "§c-" + money(-amount) : "§a+" + money(amount);
		}

		private void drawCrops(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			double have = amount(config.boneMeal), mealPrice = priceOf("minecraft:bone_meal");
			g.text(font, "§7My bone meal", left + 238, 51, CREAM);
			g.text(font, "§aPlant", left + 20, 70, CREAM);
			g.text(font, "§aYou get", left + 126, 70, CREAM);
			g.text(font, "§aSell as", left + 172, 70, CREAM);
			g.text(font, "§aProfit/meal", left + 272, 70, CREAM);
			if (have > 0) g.text(font, "§aProfit", left + 334, 70, CREAM);
			List<CropValue> list = sortedCrops();
			scrollBar(g, left, list.size());
			String hint = "§7Profit is after paying " + (myPrice("minecraft:bone_meal") == null ? "§e" : "§b") + money(mealPrice) + "§7 per bone meal. Hover for the math.";
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				CropValue v = list.get(scroll + i);
				Crop c = v.crop();
				Drop main = c.drops().get(0);
				int y = 82 + i * 18;
				double profit = v.money() - mealPrice; // for one bone meal
				if (rowBack(g, i, left, mouseX, mouseY)) {
					StringJoiner all = new StringJoiner("§7, ");
					if (c.tree() != null) all.add("§r" + number(c.tree().logs()) + " logs").add(otherDrops(c.tree()));
					else for (Drop d : c.drops()) all.add((d.n() < 0 ? "§c" : "§r") + number(d.n()) + " " + name(d.id()));
					hint = "§7Sells " + money(v.money() * c.boneMeal()) + " - " + number(c.boneMeal()) + " bone meal " + money(mealPrice * c.boneMeal())
							+ " = " + signed(profit * c.boneMeal()) + "§7. You get " + all + (c.note().isEmpty() ? "" : "§7. " + c.note());
				}
				String icon = c.tree() == null ? main.id() : c.tree().sapling();
				g.item(stack(icon), left, y);
				g.text(font, clip((scroll + i == 0 ? "§a§l" : "") + cropName(c), 103), left + 20, y + 5, CREAM);
				g.text(font, "§7" + String.format(main.n() / c.boneMeal() >= 10 ? "%.0f" : "%.2f", main.n() / c.boneMeal()), left + 126, y + 5, CREAM);
				String sell = v.craft() == null ? main.id() : v.craft();
				g.item(stack(sell), left + 170, y);
				g.text(font, clip(name(sell), 80), left + 189, y + 5, CREAM);
				boolean unknown = priceOf(main.id()) == 0;
				g.text(font, unknown ? "§8no price" : signed(profit), left + 272, y + 5, CREAM);
				if (have > 0 && !unknown) g.text(font, signed(profit * have), left + 334, y + 5, CREAM);
			}
			List<String> lines = wrap(hint, 380);
			if (lines.size() > 1) g.text(font, lines.get(0), left, height - 25, CREAM);
			g.text(font, clip(lines.get(Math.min(1, lines.size() - 1)), 380), left, height - 15, CREAM);
		}

		private static List<TreeValue> sortedTrees() {
			List<TreeValue> list = new ArrayList<>();
			for (Tree t : TREES) list.add(treeValue(t));
			list.sort(Comparator.comparingDouble((TreeValue v) -> -v.total()));
			return list;
		}

		private static String number(double n) {
			return n >= 100 || n == Math.rint(n) ? compact(n) : String.format("%.1f", n);
		}

		// Everything a tree gives besides logs, with what each part sells for
		private static String otherDrops(Tree t) {
			StringJoiner text = new StringJoiner(" + ");
			String replant = " §c- " + t.saplings() + " " + (t.nether() ? "fungus" : t.saplings() == 1 ? "sapling" : "saplings") + " to replant";
			if (t.nether()) text.add(drop(t.leaves(), "wart blocks", t.leaf())).add(drop(SHROOMLIGHTS, "shroomlights", "minecraft:shroomlight"));
			else if (config.shears) text.add(drop(t.leaves(), "leaves", t.leaf()));
			else {
				text.add(drop(t.leaves() * t.saplingChance(), "saplings", t.sapling())).add(drop(t.leaves() * 0.03, "sticks", "minecraft:stick"));
				if (t.apples()) text.add(drop(t.leaves() * 0.005, "apples", "minecraft:apple"));
			}
			return text + replant;
		}

		private static String drop(double n, String what, String id) {
			double price = priceOf(id);
			return "§r" + number(n) + " " + what + " §e" + (price == 0 ? "(no price)" : money(n * price)) + "§7";
		}

		private void drawTrees(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			g.text(font, "§7Trees/hour", left + 248, 51, CREAM);
			g.text(font, "§aTree", left + 20, 70, CREAM);
			g.text(font, "§aLogs", left + 86, 70, CREAM);
			g.text(font, "§aCraft logs into", left + 112, 70, CREAM);
			g.text(font, "§aLogs $", left + 212, 70, CREAM);
			g.text(font, "§aOther $", left + 256, 70, CREAM);
			g.text(font, "§aPer tree", left + 300, 70, CREAM);
			double perHour = amount(config.treesPerHour);
			if (perHour > 0) g.text(font, "§aHour", left + 346, 70, CREAM);
			List<TreeValue> list = sortedTrees();
			scrollBar(g, left, list.size());
			String hint = "§7Click a tree to see everything you can craft from it, best first.";
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				TreeValue v = list.get(scroll + i);
				Tree t = v.tree();
				int y = 82 + i * 18;
				if (rowBack(g, i, left, mouseX, mouseY)) {
					hint = "§7Other: " + otherDrops(t);
				}
				g.item(stack(t.sapling()), left, y);
				g.text(font, (scroll + i == 0 ? "§a§l" : "") + t.name(), left + 20, y + 5, CREAM);
				g.text(font, "§7" + number(t.logs()), left + 86, y + 5, CREAM);
				if (v.craft() == null) g.text(font, "§7Sell them raw", left + 112, y + 5, CREAM);
				else {
					g.item(stack(v.craft()), left + 110, y);
					g.text(font, clip(name(v.craft()), 80), left + 129, y + 5, CREAM);
				}
				g.text(font, "§e" + money(v.logs()), left + 212, y + 5, CREAM);
				g.text(font, (v.extras() < 0 ? "§c-" : "§e") + money(Math.abs(v.extras())), left + 256, y + 5, CREAM);
				g.text(font, "§a" + money(v.total()), left + 300, y + 5, CREAM);
				if (perHour > 0) g.text(font, "§a" + money(v.total() * perHour), left + 346, y + 5, CREAM);
			}
			g.text(font, clip(hint, 380), left, height - 15, CREAM);
		}

		// Everything you can craft from one tree's logs, by money per tree
		private void drawTree(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			Tree t = treeOpen;
			List<LogCraft> list = logCrafts(t);
			scrollBar(g, left, list.size());
			g.text(font, "§a§l" + t.name() + " §r§7" + number(t.logs()) + " logs, sold raw: §e" + money(t.logs() * priceOf(t.log())), left + 58, 45, CREAM);
			g.text(font, clip(otherDrops(t).replace(" to replant", ""), 322), left + 58, 56, CREAM);
			g.text(font, "§aCraft", left + 20, 70, CREAM);
			g.text(font, "§aPer tree", left + 170, 70, CREAM);
			g.text(font, "§aSells for", left + 230, 70, CREAM);
			g.text(font, "§aMoney per tree", left + 296, 70, CREAM);
			if (list.isEmpty()) g.text(font, "§7Selling the logs raw is best right now.", left, 86, CREAM);
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				LogCraft c = list.get(scroll + i);
				int y = 82 + i * 18;
				rowBack(g, i, left, mouseX, mouseY);
				g.item(stack(c.id()), left, y);
				g.text(font, (scroll + i == 0 ? "§a§l" : "") + clip(name(c.id()), scroll + i == 0 ? 124 : 144), left + 20, y + 5, CREAM);
				g.text(font, "§7" + number(c.count() * t.logs()), left + 170, y + 5, CREAM);
				g.text(font, "§e" + money(priceOf(c.id())), left + 230, y + 5, CREAM);
				g.text(font, "§a" + money(c.perLog() * t.logs()), left + 296, y + 5, CREAM);
			}
			g.text(font, "§7Only crafts that need nothing but logs. Click one for the steps.", left, height - 15, CREAM);
		}

		private List<TopPlayer> top = List.of(), topFrom;
		private int topSorted = -1;
		private List<Price> lately = List.of();
		private Map<String, Price> latelyFrom;

		private void loadTop() {
			ranksWanted = true;
			fetchRanks();
			if (latelyFrom != prices) {
				latelyFrom = prices;
				lately = latelyFrom.values().stream().filter(p -> p.lastSold() > 0 && p.paid() > RECENT_MIN)
						.sorted(Comparator.comparingDouble((Price p) -> -p.paid())).toList();
			}
			if (topFrom == ranked && topSorted == topMode) return;
			topFrom = ranked;
			topSorted = topMode;
			top = topFrom.stream().sorted(topMode == 1 ? Comparator.comparingInt(TopPlayer::rank)
					: Comparator.comparingDouble((TopPlayer p) -> -p.sold())).toList();
		}

		private List<TopPlayer> shownPlayers() {
			loadTop();
			String q = query.toLowerCase(Locale.ROOT).trim();
			return q.isEmpty() ? top : top.stream().filter(p -> p.name().toLowerCase(Locale.ROOT).contains(q)).toList();
		}

		private List<Easy> easy = List.of();
		private Map<String, Price> easyFrom;
		private List<TopPlayer> easyRanks;

		private List<Easy> shownEasy() {
			loadTop();
			if (easyFrom != prices || easyRanks != ranked) {
				easyFrom = prices;
				easyRanks = ranked;
				var self = Minecraft.getInstance().player;
				easy = easySpots(sellPrices.values(), self == null ? "" : self.getScoreboardName(), easyRanks);
			}
			Set<String> made = new HashSet<>();
			if (easyFarm) for (Craft c : scratch) if (c.farm()) made.add(c.id());
			String q = query.toLowerCase(Locale.ROOT).trim();
			return easy.stream().filter(e -> !easyFarm || farmable(e.price().id()) || made.contains(e.price().id()))
					.filter(e -> q.isEmpty() || name(e.price().id()).toLowerCase(Locale.ROOT).contains(q)).toList();
		}

		private void drawEasy(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			List<Easy> list = shownEasy();
			scrollBar(g, left, list.size());
			g.text(font, "§aItem", left + 20, 70, CREAM);
			g.text(font, "§a#1 seller now", left + 146, 70, CREAM);
			g.text(font, "§aSold", left + 240, 70, CREAM);
			g.text(font, "§aYou need", left + 284, 70, CREAM);
			g.text(font, "§aPrice", left + 338, 70, CREAM);
			if (list.isEmpty()) g.text(font, prices.isEmpty() ? "§7Loading prices..." : "§7No items found.", left, 86, CREAM);
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				Easy e = list.get(scroll + i);
				int y = 82 + i * 18;
				rowBack(g, i, left, mouseX, mouseY);
				g.item(stack(e.price().id()), left, y);
				g.text(font, clip(name(e.price().id()), 122), left + 20, y + 5, CREAM);
				g.text(font, e.holder() == null ? "§aNobody!" : "§7" + clip(e.holder(), 90), left + 146, y + 5, CREAM);
				g.text(font, "§7" + compact(e.top()), left + 240, y + 5, CREAM);
				g.text(font, "§a" + compact(e.need()), left + 284, y + 5, CREAM);
				g.text(font, "§e" + money(e.price().price()), left + 338, y + 5, CREAM);
			}
			g.text(font, ranked.isEmpty() ? "§7Your own sales aren't loaded yet, so you may need fewer than shown."
					: "§7Sell this many to take #1. Check the item page for how to craft it.", left, height - 15, CREAM);
		}

		private List<Price> movers = List.of();
		private Map<String, Price> moversFrom;

		// The instruments on both sides of the menu. All of them show real numbers.
		private void drawCockpit(GuiGraphicsExtractor g, int left) {
			int room = (width - 402) / 2, a = left - 14 - room / 2, b = left + 396 + room / 2 - 2;
			tape(g, b, "BALANCE", balance < 0 ? "--" : money(balance), -1);
			if (height < 230) return;
			if (viewerCount > 0 && home) drawRadar(g, a, room);
			// the fastest rising farmable items
			if (moversFrom != prices) {
				moversFrom = prices;
				movers = moversFrom.values().stream().filter(p -> farmable(p.id()))
						.sorted(Comparator.comparingDouble((Price p) -> -p.d1())).limit(3).toList();
			}
			center(g, "§aTOP CLIMBERS", b, height - 84);
			for (int i = 0; i < movers.size(); i++) {
				int my = height - 70 + i * 19;
				panel(g, b - 34, my, b + 34, my + 17, 3, GLASS, EDGE);
				g.item(stack(movers.get(i).id()), b - 32, my);
				g.text(font, percent(movers.get(i).d1()), b - 12, my + 5, CREAM);
			}
		}

		// Only people viewing your island, with their likely names. Hidden when nobody is.
		private void drawRadar(GuiGraphicsExtractor g, int a, int room) {
			int size = Math.min(32, room / 2 - 8), y = height - size - 24;
			for (int i = 0; i < 48; i++) {
				double t = i * Math.PI / 24;
				dot(g, a, y, t, size, EDGE);
				if (i % 2 == 0) dot(g, a, y, t, size / 2, 0x803E7D4B);
			}
			g.fill(a - size, y, a + size, y + 1, 0x503E7D4B);
			g.fill(a, y - size, a + 1, y + size, 0x503E7D4B);
			double angle = System.currentTimeMillis() / 700.0 % (Math.PI * 2);
			for (int trail = 0; trail < 10; trail++)
				for (int d = 2; d < size; d += 2) dot(g, a, y, angle - trail * 0.05, d, fade(LASER, 0.6 - trail * 0.06));
			int shown = Math.min(3, open.size());
			for (int i = 0; i < shown; i++) {
				int by = y - size / 2 + (shown == 1 ? size / 2 : i * size / (shown - 1)), bx = a + (i % 2 == 0 ? size / 3 : -size / 3);
				g.fill(bx - 1, by - 1, bx + 2, by + 2, fade(0xFFFFD36B, 0.5 + 0.5 * pulse(250)));
				String name = clip(open.get(i).name, room - 6);
				int x = a - font.width(name) / 2;
				g.fill(x - 2, by + 3, x + font.width(name) + 2, by + 13, 0xC0060D08);
				g.text(font, name, x, by + 4, CREAM);
			}
			center(g, "§aVIEWING YOU §r" + viewerCount, a, height - 16);
		}

		private void center(GuiGraphicsExtractor g, String text, int x, int y) {
			g.text(font, text, x - font.width(text) / 2, y, CREAM);
		}

		private static void dot(GuiGraphicsExtractor g, int x, int y, double angle, int distance, int color) {
			int px = x + (int) Math.round(Math.cos(angle) * distance), py = y + (int) Math.round(Math.sin(angle) * distance);
			g.fill(px, py, px + 1, py + 1, color);
		}

		// A moving scale like the speed and altitude tapes in a jet
		private void tape(GuiGraphicsExtractor g, int x, String label, String value, int direction) {
			int top = 26, bottom = height < 230 ? height - 14 : height - 104, middle = (top + bottom) / 2;
			center(g, "§7" + label, x, 12);
			int move = (int) (System.currentTimeMillis() / 90 % 10);
			for (int y = top + (direction > 0 ? move : 9 - move); y < bottom; y += 10) {
				double near = 1 - Math.abs(y - middle) / (double) Math.max(1, middle - top);
				int size = (y - top) / 10 % 2 == 0 ? 10 : 5;
				g.fill(x - 30, y, x - 30 + size, y + 1, fade(LASER, 0.15 + near * 0.6));
				g.fill(x + 30 - size, y, x + 30, y + 1, fade(LASER, 0.15 + near * 0.6));
			}
			panel(g, x - 34, middle - 10, x + 34, middle + 10, 4, 0xF0102818, LASER);
			center(g, "§e" + value, x, middle - 4);
		}


		private void drawSell(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			List<Stock> list = stock();
			scrollBar(g, left, list.size());
			double total = 0, later = 0;
			for (Stock x : list) {
				total += x.worth();
				later += x.worth() * (1 + x.price().d1() / 100);
			}
			g.text(font, "§e" + money(total) + " §7now, about §e" + money(later) + " §7tomorrow at this pace", left, 51, CREAM);
			g.text(font, "§aItem", left + 20, 70, CREAM);
			g.text(font, "§aHave", left + 150, 70, CREAM);
			g.text(font, "§aWorth", left + 194, 70, CREAM);
			g.text(font, "§a24h", left + 256, 70, CREAM);
			g.text(font, "§aIdea", left + 316, 70, CREAM);
			if (list.isEmpty()) g.text(font, "§7Nothing in your inventory has a price.", left, 86, CREAM);
			for (int i = 0; i < rows() && scroll + i < list.size(); i++) {
				Stock x = list.get(scroll + i);
				int y = 82 + i * 18;
				rowBack(g, i, left, mouseX, mouseY);
				g.item(stack(x.price().id()), left, y);
				g.text(font, clip(name(x.price().id()), 126), left + 20, y + 5, CREAM);
				g.text(font, "§7" + compact(x.count()), left + 150, y + 5, CREAM);
				g.text(font, "§e" + money(x.worth()), left + 194, y + 5, CREAM);
				g.text(font, percent(x.price().d1()), left + 256, y + 5, CREAM);
				g.text(font, advice(x.price()), left + 316, y + 5, CREAM);
			}
			g.text(font, "§7Based on where the price has been heading. It can always turn around.", left, height - 15, CREAM);
		}

		private List<Price> shownRecent() {
			loadTop();
			String q = query.toLowerCase(Locale.ROOT).trim();
			return lately.stream().filter(p -> !recentFarm || farmable(p.id()))
					.filter(p -> q.isEmpty() || name(p.id()).toLowerCase(Locale.ROOT).contains(q)).toList();
		}

		// The list on a player's page
		private List<Sale> playerSales() {
			TopPlayer who = openPlayer();
			if (who == null) return List.of();
			if (allSales) return who.sales();
			if (lately2 == null || latelyWho != who || latelySnap != latest) {
				latelyWho = who;
				latelySnap = latest;
				lately2 = recentSales(who);
			}
			return lately2.sales();
		}

		private TopPlayer openPlayer() {
			loadTop();
			return top.stream().filter(p -> p.name().equals(player)).findFirst().orElse(null);
		}

		private int topSize() {
			if (player != null) return playerSales().size();
			loadTop();
			return topMode == 3 ? shownEasy().size() : topMode == 2 ? shownRecent().size() : shownPlayers().size();
		}

		private void drawTop(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			loadTop();
			int size = topSize();
			scrollBar(g, left, size);
			TopPlayer who = player == null ? null : openPlayer();
			boolean recent = who == null && topMode == 2;
			if (who != null) {
				List<Sale> theirs = playerSales();
				g.text(font, "§a§l" + who.name() + " §r§7#" + who.rank() + ", sold §e" + money(who.sold()) + " §7all time", left + 58, 45, CREAM);
				if (allSales) g.text(font, "§7" + Math.round(who.overall()) + " points, achievements §r" + Math.round(who.achievements()) + "%", left + 58, 56, CREAM);
				else if (theirs.isEmpty()) g.text(font, "§7No sales in the last " + duration(lately2.since() / 1000), left + 58, 56, CREAM);
				else {
					String main = theirs.get(0).id();
					Craft from = craftOf(scratch, main);
					String how = from == null ? "" : " §7from " + name(from.route().get(0));
					g.text(font, clip((lately2.measured() ? "§7Likely making: §a" : "§7Best guess: §a") + name(main) + how, 232), left + 58, 56, CREAM);
				}
				g.text(font, "§aItem", left + 20, 70, CREAM);
				g.text(font, "§aSold", left + 170, 70, CREAM);
				g.text(font, "§aEarned ~", left + 225, 70, CREAM);
				g.text(font, allSales ? "§aPrice now" : "§aShare", left + 290, 70, CREAM);
				g.text(font, "§aRank", left + 350, 70, CREAM);
			} else if (recent) {
				g.text(font, "§aItem", left + 20, 70, CREAM);
				g.text(font, "§aPrice", left + 150, 70, CREAM);
				g.text(font, "§aSold 24h", left + 204, 70, CREAM);
				g.text(font, "§aMade 24h", left + 262, 70, CREAM);
				g.text(font, "§aLast sold", left + 322, 70, CREAM);
				if (size == 0) g.text(font, prices.isEmpty() ? "§7Loading prices..." : "§7No items found.", left, 86, CREAM);
			} else {
				g.text(font, "§aPlayer", left + 26, 70, CREAM);
				g.text(font, "§aSold", left + 134, 70, CREAM);
				g.text(font, topMode == 1 ? "§aPoints" : "§aRank", left + 190, 70, CREAM);
				g.text(font, "§a#1 in", left + 230, 70, CREAM);
				g.text(font, "§aBest item", left + 274, 70, CREAM);
				if (size == 0) g.text(font, "§7" + (ranked.isEmpty() ? rankStatus : "No players found."), left, 86, CREAM);
			}
			List<Price> sold = recent ? shownRecent() : List.of();
			List<TopPlayer> players = who == null && !recent ? shownPlayers() : List.of();
			var self = Minecraft.getInstance().player;
			String me = self == null ? "" : self.getScoreboardName();
			for (int i = 0; i < rows() && scroll + i < size; i++) {
				int n = scroll + i, y = 82 + i * 18;
				rowBack(g, i, left, mouseX, mouseY);
				if (who != null) {
					Sale s = playerSales().get(n);
					g.item(stack(s.id()), left, y);
					g.text(font, clip(name(s.id()), 144), left + 20, y + 5, CREAM);
					g.text(font, "§7" + compact(s.units()), left + 170, y + 5, CREAM);
					g.text(font, "§e" + money(s.money()), left + 225, y + 5, CREAM);
					g.text(font, "§7" + (allSales ? money(priceOf(s.id())) : Math.round(100 * s.money() / Math.max(1, lately2.total())) + "%"), left + 290, y + 5, CREAM);
					g.text(font, (s.rank() == 1 ? "§6" : s.rank() <= 3 ? "§e" : "§7") + "#" + s.rank(), left + 350, y + 5, CREAM);
				} else if (recent) {
					Price p = sold.get(n);
					g.item(stack(p.id()), left, y);
					g.text(font, clip(name(p.id()), 126), left + 20, y + 5, CREAM);
					g.text(font, "§e" + money(p.price()), left + 150, y + 5, CREAM);
					g.text(font, "§7" + compact(p.sold()), left + 204, y + 5, CREAM);
					g.text(font, "§a" + money(p.paid()), left + 262, y + 5, CREAM);
					g.text(font, "§7" + duration(Math.max(0, (System.currentTimeMillis() - p.lastSold()) / 1000)) + " ago", left + 322, y + 5, CREAM);
				} else {
					TopPlayer p = players.get(n);
					int place = topMode == 1 ? p.rank() : top.indexOf(p) + 1;
					g.text(font, (place == 1 ? "§6" : place <= 3 ? "§e" : "§7") + place, left + 2, y + 5, CREAM);
					g.text(font, (p.name().equals(me) ? "§a§l" : "") + p.name(), left + 26, y + 5, CREAM);
					g.text(font, "§e" + money(p.sold()), left + 134, y + 5, CREAM);
					g.text(font, "§7" + (topMode == 1 ? String.valueOf(Math.round(p.overall())) : "#" + p.rank()), left + 190, y + 5, CREAM);
					g.text(font, "§7" + p.first(), left + 230, y + 5, CREAM);
					if (p.sales().isEmpty()) continue;
					g.item(stack(p.sales().get(0).id()), left + 274, y);
					g.text(font, clip(name(p.sales().get(0).id()), 86), left + 294, y + 5, CREAM);
				}
			}
			String hint = recent ? "Items that made over $1M in the last 24h. Click one for its page." : who == null ? "All-time sales, not balances. Click a player for their items."
					: !allSales ? lately2.measured() ? "What they sold in the " + duration(lately2.since() / 1000) + " between the last two updates, at today's prices."
					: "A guess for now. Real numbers show after the rankings update again."
					: who.first() + " first, " + who.second() + " second and " + who.third() + " third places. Earned uses the average price.";
			g.text(font, "§7" + clip(hint, 380), left, height - 15, CREAM);
		}

		private static String plain(Double price) {
			if (price == null) return "";
			return price == Math.rint(price) ? String.valueOf(price.longValue()) : String.valueOf(price);
		}

		// Finds an item by its name, or by the start of its name
		private static String findItem(String typed) {
			String q = typed.strip().toLowerCase(Locale.ROOT);
			if (q.isEmpty()) return null;
			String start = null;
			for (String id : prices.keySet()) {
				String n = name(id).toLowerCase(Locale.ROOT);
				if (n.equals(q)) return id;
				if (start == null && n.startsWith(q)) start = id;
			}
			return start;
		}

		// Your prices apart from bone and bone meal, which have their own boxes
		private static List<String> otherPrices() {
			return config.mine.keySet().stream()
					.filter(id -> !id.equals("minecraft:bone") && !id.equals("minecraft:bone_meal")).toList();
		}

		// One farm on the Best to farm screen. money is the profit for one bone meal, or for one block broken.
		record Pick(String name, String icon, String sell, double money, String tip) {}
		record Block(String name, String id, double n, String tip) {}

		private static final Set<String> FLOWERS = java.util.stream.Stream.of(("sunflower lilac rose_bush peony pink_petals wildflowers dandelion poppy "
				+ "allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley blue_orchid "
				+ "torchflower pitcher_plant").split(" ")).map(x -> "minecraft:" + x).collect(java.util.stream.Collectors.toSet());

		// kind is "crop", "flower" or "tree", best first
		static List<Pick> bestPlants(String kind) {
			double meal = priceOf("minecraft:bone_meal");
			List<Pick> list = new ArrayList<>();
			for (CropValue v : sortedCrops()) {
				Crop c = v.crop();
				String main = c.drops().get(0).id();
				String is = c.tree() != null ? "tree" : FLOWERS.contains(main) ? "flower" : "crop";
				if (!is.equals(kind) || v.money() <= 0) continue;
				list.add(new Pick(cropName(c), c.tree() == null ? main : c.tree().sapling(), v.craft() == null ? main : v.craft(),
						v.money() - meal, c.note()));
			}
			return list;
		}

		// Things a Block Breaker can farm that keep coming back, without bone meal except for moss
		private static List<Block> blocks() {
			return List.of(
					new Block("Cobblestone", "cobblestone", 1, "Pickaxe on a water and lava generator"),
					new Block("Stone", "stone", 1, "Silk Touch on a stone generator"),
					new Block("Basalt", "basalt", 1, "Lava on soul soil, next to blue ice"),
					new Block("Obsidian", "obsidian", 1, "Pickaxe, water on lava from dripstone"),
					new Block("Ice", "ice", 1, "Silk Touch, water freezing in a cold biome"),
					new Block("Snow Block", "snow_block", 1, "Silk Touch, made from snow golem snow"),
					new Block("Snowballs", "snowball", 4, "Shovel on snow blocks"),
					new Block("Clay Block", "clay", 1, "Silk Touch, mud dried by dripstone"),
					new Block("Clay Balls", "clay_ball", 4, "Break clay made from mud and dripstone"),
					new Block("Amethyst", "amethyst_shard", config.fortune ? 8.8 : 4, "Pickaxe on clusters on budding amethyst"),
					new Block("Moss Block", "moss_block", 1, "Bone meal on moss next to stone"),
					new Block("Pale Moss Block", "pale_moss_block", 1, "Bone meal on pale moss next to stone"),
					new Block("Pumpkin", "pumpkin", 1, "Grows from a pumpkin stem"),
					new Block("Melon Block", "melon", 1, "Silk Touch on melons from a stem"),
					new Block("Melon Slices", "melon_slice", config.fortune ? 6.3 : 5, "Break melons from a stem"),
					new Block("Sugar Cane", "sugar_cane", 1, "Break above the bottom block"),
					new Block("Cactus", "cactus", 1, "Grows on sand"),
					new Block("Nether Wart", "nether_wart", config.fortune ? 4.5 : 3, "Grows on soul sand, replant it"),
					new Block("Chorus Fruit", "chorus_fruit", 1, "Grows on end stone, replant the flower"));
		}

		static List<Pick> bestBlocks() {
			double meal = priceOf("minecraft:bone_meal");
			List<Pick> list = new ArrayList<>();
			for (Block b : blocks()) {
				String id = "minecraft:" + b.id();
				LogCraft use = bestUse(id);
				double money = b.n() * (use == null ? priceOf(id) : use.perLog());
				if (money <= 0) continue;
				// one bone meal makes about 27 moss blocks
				if (b.id().endsWith("moss_block")) money -= meal / 26.9;
				list.add(new Pick(b.name(), id, use == null ? id : use.id(), money, b.tip()));
			}
			list.sort(Comparator.comparingDouble((Pick p) -> -p.money()));
			return list;
		}

		private void drawBest(GuiGraphicsExtractor g, int mouseX, int mouseY, int left) {
			double meal = priceOf("minecraft:bone_meal");
			g.text(font, "§7Bone meal " + (myPrice("minecraft:bone_meal") == null ? "§e" : "§b") + money(meal), left + 238, 51, CREAM);
			String[] titles = {"Best crop", "Best tree", "Best flower", "Best block"};
			List<List<Pick>> lists = List.of(bestPlants("crop"), bestPlants("tree"), bestPlants("flower"), bestBlocks());
			String hint = "§7Plants: profit per bone meal. Blocks: money per break. Hover for how.";
			for (int i = 0; i < 4; i++) {
				int x = left + i % 2 * 194, y = 68 + i / 2 * 78;
				List<Pick> list = lists.get(i);
				bestCard(g, x, y, titles[i], list);
				if (mouseX >= x && mouseX < x + 186 && mouseY >= y && mouseY < y + 76 && !list.isEmpty() && !list.get(0).tip().isEmpty())
					hint = "§a" + list.get(0).name() + ": §7" + list.get(0).tip();
			}
			g.text(font, clip(hint, 380), left, height - 15, CREAM);
		}

		private void bestCard(GuiGraphicsExtractor g, int x, int y, String title, List<Pick> list) {
			panel(g, x, y, x + 186, y + 76, 5, GLASS, EDGE);
			brackets(g, x, y, x + 186, y + 76, 8, GREEN);
			g.text(font, "§a§l" + title, x + 5, y + 4, CREAM);
			if (list.isEmpty()) {
				g.text(font, "§7No prices yet.", x + 5, y + 20, CREAM);
				return;
			}
			Pick top = list.get(0);
			String profit = signed(top.money());
			g.text(font, profit, x + 181 - font.width(profit), y + 4, CREAM);
			g.item(stack(top.icon()), x + 4, y + 15);
			g.text(font, "§l" + clip(top.name(), 156), x + 24, y + 19, CREAM);
			g.text(font, clip("§7Sell as §r" + name(top.sell()), 176), x + 5, y + 34, CREAM);
			for (int i = 1; i < Math.min(4, list.size()); i++) {
				String amount = signed(list.get(i).money());
				int row = y + 35 + i * 10;
				g.text(font, clip("§7" + (i + 1) + ". " + list.get(i).name(), 172 - font.width(amount)), x + 5, row, CREAM);
				g.text(font, amount, x + 181 - font.width(amount), row, CREAM);
			}
		}

		private void drawOrders(GuiGraphicsExtractor g, int left) {
			g.text(font, "§7Type what /orders pays for one item.", left, 50, CREAM);
			String[] ids = {"minecraft:bone", "minecraft:bone_meal"};
			for (int i = 0; i < 2; i++) {
				int y = 66 + i * 22;
				g.item(stack(ids[i]), left, y);
				g.text(font, "§r" + name(ids[i]), left + 20, y + 5, CREAM);
				Double own = myPrice(ids[i]);
				String sell = sellPriceOf(ids[i]) == 0 ? "§7no /sell price" : "§7/sell " + money(sellPriceOf(ids[i]));
				g.text(font, (own == null ? "§7using /sell" : "§ausing " + money(own) + " §7(" + sell + "§7)"), left + 178, y + 5, CREAM);
			}
			g.text(font, "§8Fill in one and the other follows: 1 bone makes 3 bone meal.", left, 110, CREAM);
			g.text(font, "§aAnother item", left, 122, CREAM);
			g.text(font, "§aPrice each", left + 176, 122, CREAM);
			String found = findItem(orderItem);
			if (found != null) g.item(stack(found), left + 338, 133);
			List<String> others = otherPrices();
			for (int i = 0; i < others.size() && 160 + i * 20 + 18 <= height - 18; i++) {
				String id = others.get(i);
				int y = 160 + i * 20;
				g.item(stack(id), left, y);
				g.text(font, clip(name(id), 120), left + 20, y + 5, CREAM);
				g.text(font, "§b" + money(myPrice(id)) + " §7(/sell " + money(sellPriceOf(id)) + ")", left + 150, y + 5, CREAM);
			}
			g.text(font, "§7Blue prices in the lists are yours. Update them when /orders changes.", left, height - 15, CREAM);
		}

		private void drawCalculator(GuiGraphicsExtractor g, int left) {
			Price p = prices.get(config.calcItem);
			g.item(stack(config.calcItem), left, 47);
			g.text(font, "§r" + clip(name(config.calcItem), 95) + "  "
					+ (p == null ? "§7no price yet" : (myPrice(config.calcItem) == null ? "§e" : "§b") + money(p.price()) + " each"), left + 22, 51, CREAM);
			g.text(font, "§aAmount I have", left, 74, CREAM);
			g.text(font, "§aAmount I get per hour", left + 194, 74, CREAM);
			if (p == null) return;
			panel(g, left, 110, left + 186, 183, 5, GLASS, EDGE);
			brackets(g, left, 110, left + 186, 183, 10, LASER);
			panel(g, left + 194, 110, left + 380, 183, 5, GLASS, EDGE);
			brackets(g, left + 194, 110, left + 380, 183, 10, CREAM);
			double have = amount(config.have), hour = amount(config.perHour);
			g.text(font, "§7Worth right now", left + 6, 120, CREAM);
			g.text(font, result(config.have, have, p.price()), left + 6, 134, CREAM);
			g.text(font, "§7You make per hour", left + 200, 120, CREAM);
			g.text(font, result(config.perHour, hour, p.price()), left + 200, 134, CREAM);
			if (hour >= 0) {
				g.text(font, "§7Per minute: §r" + money(hour * p.price() / 60), left + 200, 152, CREAM);
				g.text(font, "§7Per day: §r" + money(hour * p.price() * 24), left + 200, 165, CREAM);
			}
			g.text(font, "§8You can type 1500, 1.5k, 2m or 3b.", left, 190, CREAM);
			g.text(font, "§8Estimate: selling a lot can lower the price.", left, 202, CREAM);
		}

		private static String result(String typed, double amount, double price) {
			if (typed.isBlank()) return "§8Type an amount above";
			return amount < 0 ? "§cNot a number" : "§a" + fullMoney(amount * price);
		}

		private void drawGraph(GuiGraphicsExtractor g, int mouseX, Price p, int left) {
			long now = System.currentTimeMillis(), length = span == 0 ? DAY : span == 1 ? 7 * DAY : 30 * DAY;
			double current = sellPriceOf(p.id());
			g.item(stack(p.id()), left, 70);
			g.text(font, "§l" + clip(name(p.id()), 180) + "§r §7/sell §e" + money(current), left + 22, 74, CREAM);
			int x0 = left + 52, x1 = left + 376, y0 = 92, y1 = height - 40;
			panel(g, left, y0 - 4, left + 380, y1 + 4, 5, GLASS, EDGE);
			List<Point> list = points(p.id(), length + 60_000, now);
			if (list.size() < 2) {
				g.text(font, "§7Not enough history yet. Try a longer time.", left + 8, y0 + 6, CREAM);
				return;
			}
			double low = list.stream().mapToDouble(Point::price).min().getAsDouble();
			double high = list.stream().mapToDouble(Point::price).max().getAsDouble();
			double pad = high > low ? (high - low) * 0.1 : Math.max(0.01, high * 0.1);
			double bottom = Math.max(0, low - pad), top = high + pad;
			// three guide lines with their prices
			for (int i = 0; i < 3; i++) {
				int y = y0 + (y1 - y0) * i / 2;
				g.fill(x0, y, x1, y + 1, 0x403E7D4B);
				g.text(font, "§7" + clip(money(top - (top - bottom) * i / 2), 48), left + 3, Math.min(y1 - 8, y - 4 + (i == 0 ? 4 : 0)), CREAM);
			}
			boolean up = list.get(list.size() - 1).price() >= list.get(0).price();
			int colour = up ? 0xFF6BE07F : 0xFFE0695F;
			long start = now - length;
			int lastX = -1, lastY = 0;
			for (Point point : list) {
				int x = x0 + (int) Math.max(0, Math.min(x1 - x0 - 1, (point.time() - start) * (x1 - x0 - 1) / length));
				int y = y1 - 1 - (int) Math.round((point.price() - bottom) / (top - bottom) * (y1 - y0 - 2));
				if (lastX >= 0) for (int step = lastX; step <= x; step++) {
					int a = x == lastX ? lastY : lastY + (y - lastY) * (step - lastX) / (x - lastX);
					int b = x == lastX ? y : lastY + (y - lastY) * (Math.min(x, step + 1) - lastX) / (x - lastX);
					g.fill(step, Math.min(a, b), step + 1, Math.max(a, b) + 1, colour);
				}
				g.fill(x - 1, y - 1, x + 2, y + 2, CREAM);
				lastX = x;
				lastY = y;
			}
			double change = list.get(0).price() == 0 ? 0 : (current - list.get(0).price()) / list.get(0).price() * 100;
			String info = "§7Low §r" + money(low) + "  §7High §r" + money(high) + "  §7Change " + percent(change);
			// pointing at the graph shows the nearest real price
			if (mouseX >= x0 && mouseX < x1) {
				long at = start + (long) (mouseX - x0) * length / (x1 - x0);
				Point near = list.stream().min(Comparator.comparingLong((Point x) -> Math.abs(x.time() - at))).get();
				g.fill(mouseX, y0, mouseX + 1, y1, 0x60FFF1D0);
				long ago = (now - near.time()) / 1000;
				info = "§e" + money(near.price()) + " §7" + (ago < 60 ? "now" : duration(ago) + " ago");
			}
			g.text(font, info, left, height - 27, CREAM);
			g.text(font, "§8Dots are real prices. More fill in while you play.", left, height - 14, CREAM);
		}

		private void drawDetail(GuiGraphicsExtractor g, Price p, int left) {
			g.item(stack(p.id()), left, 72);
			g.text(font, "§r§l" + name(p.id()) + "  §e" + money(p.price()), left + 22, 76, CREAM);
			g.text(font, "§aTell me to sell at", left + 200, 96, CREAM);
			Double target = config.targets.get(p.id());
			g.text(font, target == null ? "§8Type a price, like 450" : sellPriceOf(p.id()) >= target
					? "§aAlready there!" : "§7Alert set for §e" + money(target), left + 200, 130, CREAM);
			Craft basic = craftOf(scratch, p.id()), cheap = craftOf(crafts, p.id());
			if (basic != null || cheap != null) {
				boolean same = basic != null && cheap != null && basic.materials().equals(cheap.materials());
				int next = drawRoute(g, same ? "From scratch (also cheapest)" : "From scratch", basic, left + 200, 144);
				if (!same) drawRoute(g, "Cheapest way", cheap, left + 200, next);
			}
			String[] lines = {
					"§71 hour:  " + percent(p.h1()), "§724 hours:  " + percent(p.d1()),
					"§77 days:  " + percent(p.d7()), "§730 days:  " + percent(p.d30()),
					"§7Sold in 24h:  §r" + compact(p.sold()), "§7Paid in 24h:  §a" + money(p.paid()),
					"§7Paid all time:  §a" + money(p.allPaid()), "", "§a§lTop Sellers"};
			int y = 94;
			for (String line : lines) {
				g.text(font, line, left, y, CREAM);
				y += 11;
			}
			String[] colors = {"§6", "§r", "§c"};
			for (int i = 0; i < p.sellers().size(); i++) {
				Seller s = p.sellers().get(i);
				g.text(font, colors[Math.min(i, 2)] + "#" + (i + 1) + " " + s.name() + " §7- "
						+ compact(s.units()) + " sold", left, y, CREAM);
				y += 11;
			}
		}

		@Override
		public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
			int max = Math.max(0, size() - rows());
			scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(vertical) * 3));
			return true;
		}

		private void dragTo(double y) {
			int track = rows() * 18, max = Math.max(0, size() - rows());
			int bar = Math.max(12, track * rows() / Math.max(1, size()));
			double at = (y - 82 - bar / 2.0) / Math.max(1, track - bar);
			scroll = (int) Math.round(Math.max(0, Math.min(1, at)) * max);
		}

		@Override
		public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
			if (!dragging) return super.mouseDragged(event, dx, dy);
			dragTo(event.y());
			return true;
		}

		@Override
		public boolean mouseReleased(MouseButtonEvent event) {
			dragging = false;
			return super.mouseReleased(event);
		}

		private boolean hasList() {
			return selected == null && tab != SESSION && tab != MACROS && tab != SETTINGS && tab != ORDERS && tab != HACKS && tab != BLOCKS && tab != INFO && tab != PLACE && tab != KICK_LIST
					&& !(tab == CALC && !trees && !crops && config.calcItem != null);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (super.mouseClicked(event, doubleClick)) return true;
			for (Btn b : buttons) {
				if (event.button() != 0 || !b.over(event.x(), event.y())) continue;
				b.action().run();
				cached = null;
				cachedCrafts = null;
				save();
				rebuildWidgets();
				return true;
			}
			if (selected == null && tab == SETTINGS && event.y() >= 197 && event.y() < 211) {
				int cell = (int) Math.floor((event.x() - (width / 2 - 190 + 91)) / 17);
				if (cell >= 0 && cell <= MAX_AIR_JUMPS) { config.airJumps = cell; save(); return true; }
			}
			double side = event.x() - (width / 2 - 190);
			if (hasList() && event.button() == 0 && side >= 383 && side <= 394 && event.y() >= 82
					&& event.y() < 82 + rows() * 18 && size() > rows()) {
				dragging = true;
				dragTo(event.y());
				return true;
			}
			if (!hasList() || tab == VIEWERS_TAB || event.y() < 82
					|| Math.abs(event.x() - width / 2.0) > 192) return false;
			int row = (int) ((event.y() - 82) / 18);
			if (row >= rows() || scroll + row >= size()) return false;
			if (tab == CALC && crops) {
				selected = sortedCrops().get(scroll + row).crop().drops().get(0).id();
				rebuildWidgets();
				return true;
			}
			if (tab == CALC && trees) {
				if (treeOpen != null) selected = logCrafts(treeOpen).get(scroll + row).id();
				else treeOpen = sortedTrees().get(scroll + row).tree();
				if (selected == null) scroll = 0;
				rebuildWidgets();
				return true;
			}
			if (tab == SELL) {
				selected = stock().get(scroll + row).price().id();
				rebuildWidgets();
				return true;
			}
			if (tab == BALTOP) {
				int n = scroll + row;
				if (player != null) selected = playerSales().get(n).id();
				else if (topMode == 3) selected = shownEasy().get(n).price().id();
				else if (topMode == 2) selected = shownRecent().get(n).id();
				else { player = shownPlayers().get(n).name(); scroll = 0; }
				rebuildWidgets();
				return true;
			}
			String id = tab == CRAFT ? visibleCrafts().get(scroll + row).id() : visible().get(scroll + row).id();
			if (event.button() == 1) {
				toggle(config.favorites, id);
				cached = null;
				cachedCrafts = null;
				save();
			} else if (tab == CALC) {
				config.calcItem = id;
				query = "";
				cached = null;
				cachedCrafts = null;
				save();
				rebuildWidgets();
			} else {
				selected = id;
				rebuildWidgets();
			}
			return true;
		}
	}
}
