# BarterShops

> Player-run sign shops for TF-Minecraft.

BarterShops turns a sign and a stocked chest into a place to trade. Players can buy goods from a shop or sell matching items back to its owner, with payments handled in denars. It gives market stalls and local businesses a practical role in the world: the stock is in the chest, the price belongs to the owner, and the transaction happens at the sign.

## Features

- **Buy and sell shops** — support both customers purchasing stock and customers selling goods to a shop.
- **Chest-backed stock** — move real items between the shop's storage and the customer's inventory.
- **Owner-set trades** — choose the quantity and price for each transaction through an in-game creation flow.
- **Denar payments** — connect customer spending and shop-owner bank balances through DenarEconomy.
- **Diplomatic consequences** — respect trade embargoes between nations when SimpleFactions is available.
- **Shops pass on at death** — a dead owner's shop closes, then passes with the estate to the will heir or the guild leader.

## Part of the economy

BarterShops brings player businesses into the same economy as [DenarEconomy](https://github.com/TF-Minecraft/DenarEconomy) and the diplomacy of [SimpleFactions](https://github.com/TF-Minecraft/SimpleFactions). Stock, available money, and national relationships all affect whether a trade can happen.

## Documentation

[Project documentation](https://github.com/TF-Minecraft/Docs/blob/main/projects/BarterShops/README.md)

Technical documentation is maintained in [TF-Minecraft/Docs](https://github.com/TF-Minecraft/Docs).

## Messages

Every text players and staff see is in `messages.yml`, through the shared messages of
[TLibs](https://github.com/TF-Minecraft/TLibs) (2.9.1 or later). The file in `plugins/BarterShops` only holds
what the server changes; `messages-default.yml` beside it lists every text. `/tlibs messages reload` reads it
again and `/tlibs messages check` lists mistakes. The text on shop signs is not in it, because the plugin reads
it back.

## Tests

With Java 21 and the [build dependencies](https://github.com/TF-Minecraft/Docs/blob/main/projects/BarterShops/README.md#build-and-dependencies) prepared,
run `mvn clean verify`.

JUnit 5 and Mockito cover sign creation, trades, storage, embargo handling,
estate transfers and the staff trade command.
Surefire writes results to `target/surefire-reports/`, which the Build workflow
uploads. No coverage report or threshold is configured. The suite runs without
a live Minecraft server or the real economy and faction plugins.

## License

Copyright (c) 2026 TF-Minecraft contributors.

TF-Minecraft-authored material in this repository is licensed under the
[Artistic License 2.0](LICENSE). Third-party dependencies and bundled material
retain their own licenses.
