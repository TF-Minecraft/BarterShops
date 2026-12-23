package net.tfminecraft.bartershops;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import net.tfminecraft.denareconomy.api.Denars;
import net.tfminecraft.denareconomy.api.Result;
import net.tfminecraft.tlibs.character.CharacterRef;
import net.tfminecraft.tlibs.feedback.Arg;

/**
 * {@code /bartershops intent <shopId> [clear [--confirm]]}: staff inspect and clear the unfinished
 * trade that keeps a shop closed. Only a prepared trade that moved no money clears without
 * {@code --confirm}; every other state may already have moved money or items, so staff settle it by
 * hand first. Nothing clears while the ledger is not ready.
 */
final class IntentCommand implements CommandExecutor, TabCompleter {
    private static final String UNREADABLE = "unreadable";

    enum Clear { YES, CONFIRM, LEDGER }

    private final ShopTrades trades;
    private final Path auditFile;
    private final Logger logger;

    IntentCommand(ShopTrades trades, Path auditFile, Logger logger) {
        this.trades = trades;
        this.auditFile = auditFile;
        this.logger = logger;
    }

    /** Whether a trade may be cleared: the table in the BarterShops guide. */
    static Clear clearable(String state, Optional<Result> posting, boolean ledgerReady) {
        if (!ledgerReady) return Clear.LEDGER;
        boolean noMoney = posting.isEmpty() || posting.get() == Result.REFUSED;
        return "prepared".equals(state) && noMoney ? Clear.YES : Clear.CONFIRM;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ShopEvents.ADMIN_PERMISSION)) {
            Texts.noPermission(sender);
            return true;
        }
        boolean clear = args.length >= 3 && args[2].equalsIgnoreCase("clear");
        boolean confirm = clear && args.length == 4 && args[3].equalsIgnoreCase("--confirm");
        if (args.length < 2 || !args[0].equalsIgnoreCase("intent") || (args.length >= 3 && !clear)
                || (args.length == 4 && !confirm) || args.length > 4) {
            Texts.send(sender, "command.usage");
            return true;
        }
        String shopId;
        try {
            shopId = UUID.fromString(args[1]).toString();
        } catch (IllegalArgumentException ex) {
            Texts.send(sender, "command.shop-id-invalid");
            return true;
        }
        ShopTrades.Intent intent;
        try {
            Optional<ShopTrades.Intent> found = trades.inspect(shopId);
            if (found.isEmpty()) {
                Texts.send(sender, "command.nothing-unfinished", Arg.text("shop", shopId));
                return true;
            }
            intent = found.get();
        } catch (IOException ex) {
            intent = new ShopTrades.Intent(null, null, UNREADABLE);
            Texts.send(sender, "command.unreadable", Arg.text("shop", shopId), Arg.text("reason", ex.getMessage()));
        }
        boolean ledgerReady = Denars.ready();
        Optional<Result> posting = ledgerReady && intent.operationId() != null
                ? Denars.status(intent.operationId()) : Optional.empty();
        String postingText = !ledgerReady ? "unknown (ledger not ready)"
                : intent.operationId() == null ? "unknown" : posting.map(Result::name).orElse("absent");
        String summary = "shop " + shopId + " state " + intent.state() + ", posting " + postingText
                + (intent.operationId() == null ? "" : ", operation " + intent.operationId())
                + (intent.request() == null ? "" : ", " + describe(intent.request()));
        Clear verdict = clearable(intent.state(), posting, ledgerReady);
        if (!clear) {
            show(sender, shopId, intent, postingText, verdict);
            ShopAudit.record(auditFile, logger, sender.getName(), "viewed the trade at " + summary);
            return true;
        }
        if (verdict == Clear.LEDGER) {
            Texts.send(sender, "command.not-cleared");
            return true;
        }
        if (verdict == Clear.CONFIRM && !confirm) {
            show(sender, shopId, intent, postingText, verdict);
            return true;
        }
        try {
            trades.clear(shopId);
        } catch (IOException ex) {
            Texts.send(sender, "command.clear-failed", Arg.text("reason", ex.getMessage()));
            return true;
        }
        ShopAudit.record(auditFile, logger, sender.getName(),
                "cleared the trade at " + summary + (confirm ? " (confirmed)" : ""));
        Texts.send(sender, "command.cleared", Arg.text("shop", shopId));
        Texts.send(sender, "command.estate-hint");
        return true;
    }

    private static void show(CommandSender sender, String shopId, ShopTrades.Intent intent, String posting, Clear verdict) {
        Texts.send(sender, "command.unfinished", Arg.text("shop", shopId), Arg.text("state", intent.state()),
                Arg.text("posting", posting));
        if (intent.operationId() != null)
            Texts.send(sender, "command.operation", Arg.text("operation", intent.operationId()));
        if (intent.request() != null) {
            ShopTrades.Request request = intent.request();
            Texts.send(sender, "command.trade", Arg.text("direction", request.direction()),
                    Arg.text("quantity", request.quantity()), Arg.text("cents", request.cents()),
                    Arg.text("customer", character(request.customer())), Arg.text("owner", character(request.owner())));
        }
        Texts.send(sender, switch (verdict) {
            case YES -> "command.can-clear";
            case LEDGER -> "command.ledger-closed";
            case CONFIRM -> "prepared".equals(intent.state()) ? "command.items-not-moved" : "command.items-uncertain";
        }, Arg.text("shop", shopId));
    }

    // For the audit log. Staff see the same trade through "command.trade".
    private static String describe(ShopTrades.Request request) {
        return request.direction() + " of " + request.quantity() + " for " + request.cents() + " cents, customer "
                + character(request.customer()) + ", owner " + character(request.owner());
    }

    private static String character(CharacterRef character) {
        return character == null ? "?" : character.characterId().toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ShopEvents.ADMIN_PERMISSION)) return List.of();
        if (args.length == 1) return matching(List.of("intent"), args[0]);
        if (args.length < 2 || !args[0].equalsIgnoreCase("intent")) return List.of();
        if (args.length == 2) return matching(trades.retainedShopIds(), args[1]);
        try {
            UUID.fromString(args[1]);
        } catch (IllegalArgumentException ex) {
            return List.of();
        }
        if (args.length == 3) return matching(List.of("clear"), args[2]);
        if (args.length == 4 && args[2].equalsIgnoreCase("clear"))
            return matching(List.of("--confirm"), args[3]);
        return List.of();
    }

    private static List<String> matching(List<String> options, String prefix) {
        String typed = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
