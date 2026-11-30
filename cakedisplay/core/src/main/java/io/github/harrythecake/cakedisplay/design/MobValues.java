package io.github.harrythecake.cakedisplay.design;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The mob a design is being worked out for: its values as the names a design can use ({@code mob.health} …). One
 * instance, filled before each build on the render thread. {@link #NAMES} is also the editor's list of names.
 */
public final class MobValues {
	public float health;
	public float maxHealth;
	public float absorption;
	public String healthText = "";
	public String absorptionText = "";
	public boolean isPlayer;
	public boolean isBoss;
	public boolean isHostile;
	public boolean hasName;
	public String name = "";
	/** The custom name's colour as 0xRRGGBB (white when it has none). */
	public int nameColor = 0xFFFFFF;
	public String type = "";
	public double distance;
	public boolean hurt;
	/** "player", "boss", "armor_stand", "hostile", "neutral", "passive". */
	public String kind = "hostile";
	public boolean isInvisible;
	public boolean isGlowing;
	/** Invisible or glowing with the "mark" switch on: draw it in the mark colour. */
	public boolean marked;
	/** The mark colour as 0xAARRGGBB. */
	public int markColor = 0xFFC080FF;

	/** Name → what it is (for the editor's list). Changing over time without the health changing: only mob.distance. */
	public static final Map<String, String> NAMES = new LinkedHashMap<>();

	static {
		NAMES.put("mob.health", "health now");
		NAMES.put("mob.maxHealth", "most health");
		NAMES.put("mob.absorption", "absorption (players only on servers)");
		NAMES.put("mob.healthFraction", "health / most health, 0 to 1");
		NAMES.put("mob.absorptionFraction", "absorption / most health, 0 to 1");
		NAMES.put("mob.healthText", "\"15/20\" (Monumenta's big numbers without decimals)");
		NAMES.put("mob.absorptionText", "\"4\", or \"\" without absorption");
		NAMES.put("mob.isPlayer", "another player");
		NAMES.put("mob.isBoss", "the Wither or the Ender Dragon");
		NAMES.put("mob.isHostile", "a monster");
		NAMES.put("mob.hasName", "has a custom name (Monumenta's named mobs)");
		NAMES.put("mob.name", "its custom name as plain text");
		NAMES.put("mob.nameColor", "its custom name's colour (a number, compare with #rrggbb)");
		NAMES.put("mob.type", "\"minecraft:zombie\"");
		NAMES.put("mob.distance", "blocks from you (redrawn every frame when used)");
		NAMES.put("mob.hurt", "was hit in the last half second");
		NAMES.put("mob.kind", "\"hostile\", \"neutral\", \"passive\", \"player\", \"boss\" or \"armor_stand\"");
		NAMES.put("mob.isInvisible", "invisible (gets a bar when it wears armor / holds an item, or glows)");
		NAMES.put("mob.isGlowing", "has the glowing outline");
		NAMES.put("mob.marked", "invisible or glowing, with \"Mark invisible / glowing\" on");
		NAMES.put("mob.markColor", "the mark colour from the settings");
	}

	/** The design names that change every frame on their own (a design using one is worked out every frame). */
	public static boolean perFrame(String name) {
		return name.equals("mob.distance");
	}

	/** A supplier for a design name, or null when it isn't one of ours. */
	public Supplier<?> local(String name) {
		return switch (name) {
			case "mob.health" -> () -> (double) health;
			case "mob.maxHealth" -> () -> (double) maxHealth;
			case "mob.absorption" -> () -> (double) absorption;
			case "mob.healthFraction" -> () -> (double) fraction(health, maxHealth);
			case "mob.absorptionFraction" -> () -> (double) fraction(absorption, maxHealth);
			case "mob.healthText" -> () -> healthText;
			case "mob.absorptionText" -> () -> absorptionText;
			case "mob.isPlayer" -> () -> isPlayer;
			case "mob.isBoss" -> () -> isBoss;
			case "mob.isHostile" -> () -> isHostile;
			case "mob.hasName" -> () -> hasName;
			case "mob.name" -> () -> name;
			case "mob.nameColor" -> () -> (double) (0xFF000000L | nameColor);
			case "mob.type" -> () -> type;
			case "mob.distance" -> () -> distance;
			case "mob.hurt" -> () -> hurt;
			case "mob.kind" -> () -> kind;
			case "mob.isInvisible" -> () -> isInvisible;
			case "mob.isGlowing" -> () -> isGlowing;
			case "mob.marked" -> () -> marked;
			case "mob.markColor" -> () -> (double) (markColor & 0xFFFFFFFFL);
			default -> null;
		};
	}

	/** Copies every value of {@code o} into this one (whose suppliers a compiled design reads). */
	public void set(MobValues o) {
		health = o.health;
		maxHealth = o.maxHealth;
		absorption = o.absorption;
		healthText = o.healthText;
		absorptionText = o.absorptionText;
		isPlayer = o.isPlayer;
		isBoss = o.isBoss;
		isHostile = o.isHostile;
		hasName = o.hasName;
		name = o.name;
		nameColor = o.nameColor;
		type = o.type;
		distance = o.distance;
		hurt = o.hurt;
		kind = o.kind;
		isInvisible = o.isInvisible;
		isGlowing = o.isGlowing;
		marked = o.marked;
		markColor = o.markColor;
	}

	/** Fills healthText and absorptionText from the numbers (call after setting them). */
	public MobValues texts() {
		healthText = io.github.harrythecake.cakedisplay.HealthText.format(health, maxHealth);
		absorptionText = absorption > 0 ? io.github.harrythecake.cakedisplay.HealthText.number(absorption) : "";
		return this;
	}

	static float fraction(float v, float max) {
		return max <= 0 ? 0 : Math.max(0, Math.min(1, v / max));
	}

	/** Sample mobs for the editor's preview: hurt, full, with absorption, a player, a named mob. */
	public static MobValues sample(int which) {
		MobValues v = new MobValues();
		v.maxHealth = 20;
		v.health = 20;
		v.type = "minecraft:zombie";
		v.isHostile = true;
		switch (which) {
			case 0 -> v.health = 7;
			case 2 -> v.absorption = 8;
			case 3 -> {
				v.isPlayer = true;
				v.isHostile = false;
				v.type = "minecraft:player";
				v.absorption = 4;
				v.health = 16;
			}
			case 5 -> {
				v.isInvisible = true;
				v.isGlowing = true;
				v.marked = true;
				v.health = 12;
			}
			case 4 -> {
				v.hasName = true;
				v.name = "Elite Guard";
				v.nameColor = 0xFFAA00;
				v.maxHealth = 400;
				v.health = 250;
			}
			default -> {
			}
		}
		return v.texts();
	}

	public static final int SAMPLES = 6;
}
