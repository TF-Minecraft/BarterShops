package net.tfminecraft.bartershops;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.Channel;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;
import net.tfminecraft.tlibs.feedback.SentMessages;

class TextsTest {
    private static final Pattern KEY = Pattern.compile("\"((?:create|shop|command)\\.[a-z-]+)\"");
    private static final Set<String> SETTINGS = Set.of("text", "subtitle", "type", "theme", "prefix", "channel", "sound");
    private static final Set<String> ACTION_BAR = Set.of("create.chest-too-far", "shop.inventory-full");

    @TempDir Path directory;
    private final Plugin plugin = mock(Plugin.class);
    private final Player player = mock(Player.class);
    private SentMessages sent;

    @BeforeEach
    void setUp() throws IOException {
        when(plugin.getName()).thenReturn("BarterShops");
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.getResource(anyString())).thenAnswer(
                call -> TextsTest.class.getResourceAsStream("/" + call.getArgument(0)));
        load("");
        sent = SentMessages.record();
    }

    @AfterEach
    void shippedTexts() throws IOException {
        sent.close();
        load("");
    }

    private void load(String live) throws IOException {
        Files.writeString(directory.resolve("messages.yml"), live);
        Texts.load(plugin);
    }

    private static YamlConfiguration shipped() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                TextsTest.class.getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
    }

    private static Set<String> keys() {
        YamlConfiguration yaml = shipped();
        Set<String> keys = new TreeSet<>();
        for (String group : yaml.getKeys(false))
            for (String key : yaml.getConfigurationSection(group).getKeys(false)) keys.add(group + "." + key);
        return keys;
    }

    private List<String> said() {
        return sent.all().stream().map(one -> one.message().plain()).toList();
    }

    @Test
    void everyKeyInCodeExistsAndEveryKeyInTheFileIsUsed() throws IOException {
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                // Texts only repeats keys that others send.
                if (file.endsWith("Texts.java")) continue;
                Matcher key = KEY.matcher(Files.readString(file));
                while (key.find()) used.add(key.group(1));
            }
        }
        assertFalse(used.isEmpty());
        assertEquals(keys(), used);
        assertEquals(List.of(), PluginMessages.load(plugin).problems());
    }

    @Test
    void noTextIsNamedLikeASetting() {
        YamlConfiguration yaml = shipped();
        for (String key : yaml.getKeys(true)) {
            ConfigurationSection section = yaml.getConfigurationSection(key);
            if (section != null && !section.isSet("text"))
                assertTrue(Collections.disjoint(SETTINGS, section.getKeys(false)), key);
        }
    }

    @Test
    void channelsSoundsAndTagsFollowTheGuide() {
        YamlConfiguration yaml = shipped();
        PluginMessages messages = PluginMessages.bundled(ShopMain.class);
        for (String key : keys()) {
            Message message = messages.get(key, MessageType.INFO);
            boolean bar = ACTION_BAR.contains(key);
            assertTrue(yaml.isSet(key + ".type"), key);
            assertEquals(Set.of(bar ? Channel.ACTION_BAR : Channel.CHAT), message.channels(), key);
            assertEquals(bar, message.type() == MessageType.DENIED, key);
            // The plugin plays its own sounds, and only some refusals ever had one.
            if (message.type() == MessageType.ERROR) assertEquals("none", yaml.getString(key + ".sound"), key);
            // Only staff may see a plugin name.
            assertTrue(message.type() != MessageType.STAFF || key.startsWith("command."), key);
            String visible = message.plain().replace("<shopId>", "").replace("<deathId>", "");
            assertFalse(visible.contains("<") || visible.contains(">"), () -> key + ": " + message.plain());
            if (!key.startsWith("command.")) assertFalse(visible.contains("BarterShops"), key);
        }
    }

    @Test
    void blankTextsAreNotShownUnlessATradeMayNeedSettling() throws IOException {
        for (String blank : List.of("", " ")) {
            YamlConfiguration live = new YamlConfiguration();
            for (String key : keys()) live.set(key, blank);
            load(live.saveToString());
            for (String key : keys()) {
                sent.clear();
                Texts.send(player, key, Arg.text("shop", "1"));
                boolean always = key.startsWith("command.")
                        || Set.of("shop.economy-unavailable", "shop.interrupted").contains(key);
                assertEquals(always ? 1 : 0, said().size(), key);
            }
        }
    }

    @Test
    void theServersWordingWinsAndABrokenFileKeepsTheShippedTexts() throws IOException {
        load("shop: {owner-only: 'Hands off.'}");
        Texts.send(player, "shop.owner-only");
        load("shop: {owner-only: 'Hands");
        Texts.send(player, "shop.owner-only");
        assertEquals(List.of("Hands off.", "Only the shop owner can break this shop."), said());
    }

    @Test
    void aTextThatFailsIsNotThrownAtTheTrade() {
        Arg broken = null;
        assertDoesNotThrow(() -> Texts.send(player, "shop.interrupted", broken));
        doThrow(new IllegalStateException("gone")).when(player).sendMessage(any(net.kyori.adventure.text.Component.class));
        assertDoesNotThrow(() -> Texts.noPermission(player));
        assertEquals(List.of(), said());
    }

    @Test
    void unreadableShippedTextsDoNotStopTheStart() {
        try (MockedStatic<PluginMessages> broken = mockStatic(PluginMessages.class)) {
            broken.when(() -> PluginMessages.bundled(ShopMain.class)).thenThrow(new IllegalStateException("broken jar"));
            assertNull(Texts.bundled(ShopMain.class));
        }
    }

    @Test
    void valuesAreShownAsTyped() {
        Texts.send(player, "command.clear-failed", Arg.text("reason", "<red>&cno<click:run_command:/x>"));
        assertEquals(List.of("Could not remove the trade record: <red>&cno<click:run_command:/x>"), said());
    }
}
