# TODO

### Web admin: Statistics

- [ ] Turn the “Joins and active players” panel in player stats into a graph.
- [ ] Allow users to select a date range with explicit start and end dates, in addition to preset time spans.
- [ ] When stats are filtered by a player, hide general statistics such as “Chat and relay volume” and “Unique players.”
- [ ] When stats are filtered by a player, replace “Live players” with “Active Player State,” showing the player’s active server and how long their session has been ongoing.
- [ ] Replace the current world map with a proper world map; evaluate OpenStreetMap as a source.
- [ ] Add more useful and interesting statistics to the Overview page.

### Web admin: Servers and interaction

- [ ] Include each server’s `<server>-image-share` traffic in the server’s main chat and relay volume.
- [ ] Show online users’ Baseline nicknames on the Servers tab.
- [ ] Prevent background page-data refreshes from resetting fields the user is editing.
- [ ] Automatically collapse consecutive similar messages on the Relay Traffic tab.
- [ ] Remove “Settings loaded.” from the Settings tab and explain that it was success feedback confirming the settings fetch had completed.
- [ ] Remove “Saved token” from the Settings tab and explain that the control was for keeping or removing the stored Discord bot token; preserve a clear way to remove the token if needed.

### Minecraft clients

- [ ] Fix inline rendering of Discord emojis on Minecraft clients by rendering the actual Discord emoji images rather than converting them to Unicode.
- [ ] Fix `CTRL+V` image sharing on Minecraft clients.
- [ ] Add all known GIF providers, including Tenor and Giphy, to the client URL handler.
- [ ] Make clicking anywhere on an OpenGraph link preview open its URL.

### Documentation

- [x] Create `SUGGESTIONS.md` with at least 25 ideas (no more than three sentences each) for improving the central server, mods, or development practices.