package net.tfminecraft.bartershops;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.Server;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import net.tfminecraft.tlibs.character.Characters;
import net.tfminecraft.tlibs.character.estate.EstateParticipant;

class ShopMainTest {
    @TempDir Path directory;

    @Test
    void enablesProtectionButWaitsForHeirsBeforeOpeningShops() throws IOException {
        ShopMain plugin = mock(ShopMain.class);
        Server server = mock(Server.class);
        PluginManager plugins = mock(PluginManager.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        shipsItsTexts(plugin);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.getScheduler()).thenReturn(scheduler);
        ServicesManager services = mock(ServicesManager.class);
        when(server.getServicesManager()).thenReturn(services);
        PluginCommand command = mock(PluginCommand.class);
        when(plugin.getCommand("bartershops")).thenReturn(command);
        plugin.events = new ShopEvents();
        doCallRealMethod().when(plugin).onEnable();
        ShopMain previous = ShopMain.plugin;
        try (var characters = mockStatic(Characters.class)) {
            plugin.onEnable();
            assertSame(plugin, ShopMain.plugin);
            // A first start adds the message files and nothing else: the shop folders appear with the first shop.
            try (var files = Files.list(directory)) {
                assertEquals(Set.of("messages.yml", "messages-default.yml"),
                        files.map(file -> file.getFileName().toString()).collect(Collectors.toSet()));
            }
            assertFalse(plugin.events.ready.getAsBoolean());
            verify(plugins).registerEvents(plugin.events, plugin);
            var task = org.mockito.ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(eq(plugin), task.capture(), eq(100L), eq(100L));
            characters.when(Characters::available).thenReturn(true);
            characters.when(Characters::legacyHeirsReady).thenReturn(true);
            task.getValue().run();
            assertTrue(plugin.events.ready.getAsBoolean());
            verify(command).setExecutor(any(IntentCommand.class));
            verify(command).setTabCompleter(any(IntentCommand.class));
            verify(services).register(eq(EstateParticipant.class), any(ShopEstate.class), eq(plugin), eq(ServicePriority.Normal));
            verify(scheduler).runTaskTimer(eq(plugin), any(Runnable.class), eq(1L), eq(ShopEstate.HOUR_TICKS));
        } finally {
            ShopMain.plugin = previous;
        }
    }

    @Test
    void estatesReconcileAsSoonAsShopsBecomeReadyNotAnHourLater() {
        ShopMain plugin = mock(ShopMain.class);
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Logger logger = mock(Logger.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        shipsItsTexts(plugin);
        when(plugin.getLogger()).thenReturn(logger);
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        when(server.getScheduler()).thenReturn(scheduler);
        plugin.events = new ShopEvents();
        doCallRealMethod().when(plugin).onEnable();
        ShopMain previous = ShopMain.plugin;
        java.util.concurrent.atomic.AtomicInteger reconciles = new java.util.concurrent.atomic.AtomicInteger();
        try (var characters = mockStatic(Characters.class); var estates = mockStatic(ShopEstate.class)) {
            estates.when(() -> ShopEstate.start(any(), any(), any(), any())).thenReturn((Runnable) () -> {
                if (reconciles.incrementAndGet() == 1) throw new IllegalStateException("estate service failed");
            });
            plugin.onEnable();
            var poll = org.mockito.ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskTimer(eq(plugin), poll.capture(), eq(100L), eq(100L));

            // Still waiting for heirs: no reconcile yet.
            poll.getValue().run();
            assertEquals(0, reconciles.get());

            // The poll that finds shops ready reconciles at once; a failure is logged, shops stay ready.
            characters.when(Characters::available).thenReturn(true);
            characters.when(Characters::legacyHeirsReady).thenReturn(true);
            poll.getValue().run();
            assertEquals(1, reconciles.get());
            assertTrue(plugin.events.ready.getAsBoolean());
            verify(logger).warning(startsWith("Could not reconcile shop estates once shops were ready"));

            // Later polls leave it to the hourly reconcile.
            poll.getValue().run();
            assertEquals(1, reconciles.get());
        } finally {
            ShopMain.plugin = previous;
        }
    }

    @Test
    void shopsStartAndKeepTheirFilesWhenTheTextsCannotBeLoaded() throws IOException {
        Map<String, String> saved = Map.of("Data/shop.json", "{\"type\": \"buy\"}", "trades/note.json", "{}",
                "migrations/quarantine.txt", "kept", "estates/note.json", "{}");
        for (var file : saved.entrySet()) {
            Path path = directory.resolve(file.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getValue());
        }
        ShopMain plugin = mock(ShopMain.class);
        Server server = mock(Server.class);
        PluginManager plugins = mock(PluginManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getName()).thenReturn("BarterShops");
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.getResource(anyString())).thenThrow(new IllegalStateException("broken jar"));
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.getScheduler()).thenReturn(mock(BukkitScheduler.class));
        when(server.getServicesManager()).thenReturn(mock(ServicesManager.class));
        plugin.events = new ShopEvents();
        doCallRealMethod().when(plugin).onEnable();
        ShopMain previous = ShopMain.plugin;
        try (var characters = mockStatic(Characters.class)) {
            assertDoesNotThrow(plugin::onEnable);
            verify(plugins).registerEvents(plugin.events, plugin);
            for (var file : saved.entrySet()) assertEquals(file.getValue(), Files.readString(directory.resolve(file.getKey())));
        } finally {
            ShopMain.plugin = previous;
        }
    }

    // The texts stay loaded for the tests that run after this one, so they must be the real ones.
    private static void shipsItsTexts(ShopMain plugin) {
        when(plugin.getName()).thenReturn("BarterShops");
        when(plugin.getResource(anyString())).thenAnswer(
                call -> ShopMain.class.getResourceAsStream("/" + call.getArgument(0)));
    }
}
