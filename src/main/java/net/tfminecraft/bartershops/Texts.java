package net.tfminecraft.bartershops;

import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;
import net.tfminecraft.tlibs.feedback.SharedText;

/**
 * Every text BarterShops shows, from {@code messages.yml}, which gives each one its type and place on screen.
 * {@code /tlibs messages reload} reads the server's file again. Until {@link #load} the copy in the jar is used.
 *
 * <p>Nothing here throws: a text must not stop shops from loading, or a trade or shop creation it belongs to.
 */
final class Texts {
    private static final Logger LOGGER = Logger.getLogger("BarterShops");
    private static final PluginMessages BUNDLED = bundled(ShopMain.class);
    /** A trade that may have moved money: a blank text in the server's file does not silence it. */
    private static final Set<String> ALWAYS = Set.of("shop.economy-unavailable", "shop.interrupted");
    // Typed chat numbers are answered off the main thread.
    private static volatile PluginMessages messages = BUNDLED;

    private Texts() {}

    /** The texts in the jar, or null if they cannot be read: then nothing is shown, but shops stay protected. */
    static PluginMessages bundled(Class<?> owner) {
        try {
            return PluginMessages.bundled(owner);
        } catch (RuntimeException | LinkageError failed) {
            LOGGER.log(Level.SEVERE, "Could not read the shipped messages.yml", failed);
            return null;
        }
    }

    static void load(Plugin plugin) {
        try {
            messages = PluginMessages.load(plugin);
        } catch (RuntimeException | LinkageError failed) {
            LOGGER.log(Level.SEVERE, "Could not load messages.yml, using the shipped texts", failed);
        }
    }

    /** Sends a text, unless the server's file left it blank. */
    static void send(CommandSender to, String key, Arg... args) {
        try {
            Message message = messages.get(key, MessageType.INFO, args);
            if (message.plain().isBlank()) {
                if (!ALWAYS.contains(key) && !key.startsWith("command.")) return;
                message = BUNDLED.get(key, message.type(), args);
            }
            message.send(to);
        } catch (RuntimeException | LinkageError failed) {
            LOGGER.log(Level.WARNING, "Could not show message '" + key + "'", failed);
        }
    }

    /** The wording every plugin shares, without its sound: this command never had one. */
    static void noPermission(CommandSender to) {
        try {
            Message message = messages.shared(SharedText.NO_PERMISSION);
            if (!message.plain().isBlank()) to.sendMessage(message.component());
        } catch (RuntimeException | LinkageError failed) {
            LOGGER.log(Level.WARNING, "Could not show the no-permission message", failed);
        }
    }
}
