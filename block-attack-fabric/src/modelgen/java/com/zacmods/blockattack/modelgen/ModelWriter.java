package com.zacmods.blockattack.modelgen;

import com.zacmods.blockattack.core.Sprite;
import com.zacmods.blockattack.fabric.game.BlockTheme;
import com.zacmods.blockattack.fabric.game.Part;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs during the build (not part of the mod jar): writes the block models for every {@link Part} in every
 * {@link BlockTheme} from the sprites the game itself uses for hits, so what you see is exactly what you
 * can shoot.
 *
 * <p>Each part gets one shape model, a cube for each square of its sprite, drawn to fit a single block.
 * Each theme then only adds a texture to it.
 */
public final class ModelWriter {
	private ModelWriter() {
	}

	public static void main(String[] args) throws IOException {
		Path assets = Path.of(args[0], "assets", "blockattack");
		List<String> variants = new ArrayList<>();
		for (Part part : Part.values()) {
			String name = part.getSerializedName();
			write(assets.resolve("models/block/part/" + name + ".json"), shape(part));
			for (BlockTheme theme : BlockTheme.values()) {
				String model = "part/" + name + "_" + theme.getSerializedName();
				write(assets.resolve("models/block/" + model + ".json"), """
						{
						  "parent": "blockattack:block/part/%s",
						  "textures": {
						    "all": "minecraft:block/%s"
						  }
						}
						""".formatted(name, theme.blockName(part)));
				variants.add("    \"part=%s,theme=%s\": { \"model\": \"blockattack:block/%s\" }"
						.formatted(name, theme.getSerializedName(), model));
			}
		}
		write(assets.resolve("blockstates/part.json"), "{\n  \"variants\": {\n" + String.join(",\n", variants) + "\n  }\n}\n");
	}

	private static String shape(Part part) {
		Sprite s = part.sprite();
		double size = 16.0 / part.scale();
		List<String> elements = new ArrayList<>();
		for (int y = 0; y < s.height(); y++) {
			for (int x = 0; x < s.width(); x++) {
				if (!s.solid(x, y)) {
					continue;
				}
				List<String> faces = new ArrayList<>();
				faces.add("south");
				faces.add("north");
				// Faces against a neighbouring square are never seen.
				if (!s.solid(x - 1, y)) {
					faces.add("west");
				}
				if (!s.solid(x + 1, y)) {
					faces.add("east");
				}
				if (!s.solid(x, y - 1)) {
					faces.add("down");
				}
				if (!s.solid(x, y + 1)) {
					faces.add("up");
				}
				List<String> lines = faces.stream()
						.map(f -> "        \"" + f + "\": { \"uv\": [0, 0, 16, 16], \"texture\": \"#all\" }").toList();
				elements.add("    {\n      \"from\": [%s, %s, 0],\n      \"to\": [%s, %s, %s],\n      \"faces\": {\n%s\n      }\n    }"
						.formatted(num(x * size), num(y * size), num((x + 1) * size), num((y + 1) * size), num(size),
								String.join(",\n", lines)));
			}
		}
		return "{\n  \"textures\": {\n    \"particle\": \"#all\"\n  },\n  \"elements\": [\n" + String.join(",\n", elements) + "\n  ]\n}\n";
	}

	private static String num(double v) {
		return String.format(Locale.ROOT, "%.4f", v);
	}

	private static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}
}
