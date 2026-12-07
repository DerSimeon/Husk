# Husk

Say hi to Husk, a tiny limbo server thingy for Minecraft: Java Edition. You join, you float in the void, that's pretty much it, yea not sure what to say lol.  
Maybe useful for server networks for restarts or somthing?

One Husk instance accepts every client from 1.8 to 26.3. It reads the protocol version from the handshake and speaks that version for the rest of the connection.

Husk also loads extensions called roots. A root is a jar you drop into a folder, much like a Bukkit plugin, and it gets a small API for events, scheduling and talking to players.

## Compatibility

Every version below reaches the void. "Tested in client" means someone joined with that exact vanilla client. The others go through an automated test that runs the real network pipeline from handshake to spawn for every protocol number.

| Minecraft         | Protocol   | Joins | Tested in client |
|-------------------|------------|-------|------------------|
| 1.8.x             | 47         | yes   | 1.8              |
| 1.9 to 1.12.2     | 107 to 340 | yes   |                  |
| 1.13.x            | 393 to 404 | yes   |                  |
| 1.14.x            | 477 to 498 | yes   | 1.14             |
| 1.15.x            | 573 to 578 | yes   |                  |
| 1.16 to 1.16.5    | 735 to 754 | yes   | 1.16.5           |
| 1.17.x            | 755, 756   | yes   |                  |
| 1.18 to 1.18.2    | 757, 758   | yes   | 1.18.2           |
| 1.19 to 1.19.4    | 759 to 762 | yes   | 1.19.2           |
| 1.20 to 1.20.4    | 763 to 765 | yes   | 1.20.4           |
| 1.20.5 to 1.21.11 | 766 to 774 | yes   | 1.21.11          |
| 26.1              | 775        | yes   |                  |
| 26.2              | 776        | yes   |                  |
| 26.3              | 777        | yes   | 26.3             |

Only offline mode is supported for now. Players get the usual `OfflinePlayer:<name>` UUID, as on a vanilla offline-mode server; the UUID a client sends is ignored.

Behind a Velocity proxy that uses `player-info-forwarding-mode = "modern"`, set `forwarding.mode = "velocity"` and `forwarding.secret` to the proxy's forwarding secret (or the environment variables `HUSK_FORWARDING_MODE` and `HUSK_FORWARDING_SECRET`). Husk then completes the forwarding handshake, checks its signature, and uses the name, UUID, IP address and skin the proxy forwards. Connections without valid forwarding data are kicked, so players can't join directly in this mode. It needs 1.13+ clients, the same as Velocity's modern forwarding.

## Running it

You need JDK 25.

```bash
./gradlew :husk-server:run
```

On the first start Husk writes `husk.conf` into the working directory. Edit it and restart. The options are documented in the file itself: host and port, the dimension players spawn in, whether they show up in the tab list, and the server list MOTD (written in MiniMessage). Delete the file to get the defaults back.

Set `HUSK_DEBUG=1` to log every packet going in and out.

Or with Docker. Every push to main publishes a new image:

```bash
docker run -p 25565:25565 -v husk-data:/data ghcr.io/dersimeon/husk:latest
```

`husk.conf` and the `roots/` folder live in `/data`.

## Writing a root

Depend on `husk-api` as `compileOnly`, implement `lol.simeon.husk.api.Root` and point to your class in the jar manifest:

```kotlin
tasks.jar {
    manifest {
        attributes(
            "Husk-Root-Main" to "com.example.MyRoot",
            "Husk-Root-Name" to "my-root",
            "Husk-Root-Version" to project.version.toString(),
            "Husk-Api-Version" to "1.0",
        )
    }
}
```

Put the jar in `roots/` and start the server. `husk-root-example` is a working minimal root.

`onEnable` gets a `RootContext` with the server, a logger, the event bus and a scheduler. Here is what a root can do with them.

Events (`context.events.subscribe<T> { ... }`):

- `PlayerLoginEvent` fires after login (and after Velocity forwarding) but before the client gets Login Success. Call `deny(reason)` to kick the player with that reason.
- `PlayerJoinEvent` fires once the player has spawned and can receive packets.
- `PlayerQuitEvent` fires after the connection closed. The player is no longer listed.
- `PluginMessageEvent` fires for every plugin message the client (or the proxy in front of it) sends in play.

Each root's handlers run on that root's own event thread, never on a network thread, and see events in order. A root that blocks only holds up its own events, apart from logins (below). If a handler throws, the error is logged with the root's name and the other handlers still run. Logins wait for every root's handlers, up to 5 seconds per root, counting time the root still spends on earlier events; a root that takes longer is logged and the player is kicked with "The server is busy", since that root might have denied the login. To find a misbehaving root, set `events.hang-warning` (ms) in `husk.conf` to log any handler that runs longer, with its stack trace, and `events.backlog-warning` to log any root whose unhandled events pile up past that count. Both are off by default. A root's handlers are removed when it is disabled.

Players (`context.server.players()`, `player(uuid)`, `player(name)`):

- `uuid`, `username`, `protocolVersion`, `remoteAddress` (the real IP behind Velocity), `virtualHost` (the address the client typed), `properties` (the skin, when forwarded), `isOnline`.
- `Player` is an Adventure `Audience`. `sendMessage`, `sendActionBar` and titles work on every version. Boss bars work from 1.9 and update live when you change the bar. `playSound` works on every version. Tab list header and footer, books, resource packs and `stopSound` do nothing yet.
- `sendPluginMessage(channel, data)` sends a custom payload. Use legacy names such as `BungeeCord` before 1.13 and namespaced keys such as `bungeecord:main` from 1.13. An invalid channel throws `IllegalArgumentException`.
- `transfer(host, port)` sends the client straight to another server with the Transfer packet. It needs 1.20.5 or later and returns `false` (and sends nothing) on older clients.
- `disconnect(reason)` kicks the player.
- `BungeeCord.connect(player, "lobby")` asks a BungeeCord or Velocity proxy to move the player to another server. On Velocity this needs `bungee-plugin-message-channel = true`.

Every player method can be called from any thread, including scheduler tasks. Calls on a player who has left do nothing.

## Updating to a new Minecraft version

Two tools in `tools/` do most of the work:

- `generate-packet-ids.sh` builds the packet id tables from [minecraft-data](https://github.com/PrismarineJS/minecraft-data). For versions that aren't in minecraft-data yet, it can also read the `packets.json` report from the vanilla data generator. That's how 26.3 was added.
- `derive-registries.py` rebuilds a version's registry and tag data straight from its client jar. On 26.2 it reproduces a live server capture exactly.

Both scripts explain their usage at the top of the file.

## Roadmap

- Tab list header and footer, `stopSound` and resource packs for roots.
- Send the configured brand and enforce `max-players`.

## Special thanks

- [minecraft-data](https://github.com/PrismarineJS/minecraft-data) by PrismarineJS. Their protocol definitions are where most of the packet ids and field layouts in Husk come from. Supporting 1.8 through 26.3 would have been a lot more painful without them.

## License

MIT, see [LICENSE](LICENSE).
