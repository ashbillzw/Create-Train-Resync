"""Prepare world/data/trainresync_sponsorship.dat offline. Requires NBT 1.5.1."""
import argparse
from collections import Counter
from nbt import nbt
from datetime import date, datetime, time, timedelta, timezone
import gzip
import json
import os
from pathlib import Path
import re
import tempfile
from uuid import UUID

HEADER = re.compile(r"^\[([^\]]+)\] \[([^\]]+)/INFO\](?: \[([^\]]*)\])?: (.*)$")
AUTH = re.compile(r"UUID of player (\w+) is ([\da-fA-F-]{36})$")
LOGIN = re.compile(r"(\w+)\[[^\r\n]*\] logged in with entity id -?\d+ at \(")
MONTHS = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split()


def timestamp(stamp, path, zone):
    if " " in stamp:
        day, clock = stamp.split()
        day = date(int(day[5:]), MONTHS.index(day[2:5]) + 1, int(day[:2]))
    elif re.match(r"^\d{4}-\d{2}-\d{2}", path.name):
        day, clock = date.fromisoformat(path.name[:10]), stamp
    else:
        return None
    return int(datetime.combine(day, time.fromisoformat(clock), zone).timestamp() * 1000)


def scan(path, records, zone):
    # Only charge intervals with both endpoints in this log. A crash or missing
    # archive must not turn days spent offline into playtime.
    pending, online = {}, {}
    def finish(name, end):
        if name in online:
            uuid, start = online.pop(name)
            if end > start:
                records[uuid]["intervals"].append((start, end))

    opener = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rt", encoding="utf-8", errors="replace") as lines:
        for line in lines:
            if not any(token in line for token in ("UUID of player ", " logged in with entity id ",
                    " lost connection:", " left the game", "Stopping server", "Starting minecraft server")):
                continue
            header = HEADER.fullmatch(line.rstrip("\r\n"))
            if not header:
                continue
            stamp, thread, logger, message = header.groups()
            if thread.startswith("User Authenticator") and (match := AUTH.fullmatch(message)):
                pending[match[1]] = str(UUID(match[2]))
                continue
            if thread != "Server thread":
                continue
            instant = timestamp(stamp, path, zone)
            if instant is None:
                continue
            if (not logger or "PlayerList" in logger) and (match := LOGIN.match(message)):
                name = match[1]
                online.pop(name, None)
                uuid = pending.pop(name, None)
                if uuid:
                    entry = records.setdefault(uuid, {"firstSeen": instant, "intervals": []})
                    entry["name"] = name
                    entry["firstSeen"] = min(entry["firstSeen"], instant)
                    online[name] = uuid, instant
            elif (not logger or "ServerGamePacketListener" in logger or "MinecraftServer" in logger) and (
                    match := re.fullmatch(r"(\w+) (?:lost connection:.*|left the game)", message)):
                finish(match[1], instant)
            elif message == "Stopping server":
                for name in list(online):
                    finish(name, instant)
                pending.clear()
            elif message.startswith("Starting minecraft server version"):
                online.clear()
                pending.clear()


def active_ticks(intervals):
    """Count the union of confirmed online intervals across the entire archive."""
    milliseconds = end = 0
    for start, stop in sorted(intervals):
        milliseconds += max(0, stop - max(start, end))
        end = max(end, stop)
    return milliseconds // 50


def player_files(world, directory, extension):
    result = {}
    for path in (world / directory).glob("*" + extension):
        try:
            result[str(UUID(path.stem))] = path
        except ValueError:
            continue
    return result


def advancement_time(path):
    dates = (date for value in json.loads(path.read_bytes()).values() if isinstance(value, dict)
             for date in value.get("criteria", {}).values())
    return min((int(datetime.strptime(d, "%Y-%m-%d %H:%M:%S %z").timestamp() * 1000)
                for d in dates), default=None)


def classify_welcome(uid, record, mode, vanilla, spectator, entry, ambiguous):
    """Classify letters without changing play clocks or granting access."""
    if "welcomeMail" in record or any(k in record and record[k].value for k in ("welcomeSent", "welcomePending")):
        return  # Keep current states and let the server upgrade ep receipts.
    ticks = record["playedTicks"].value
    if any(k in record and record[k].value for k in ("pre16Released", "adminReleased")):
        record["welcomeMail"] = nbt.TAG_Byte(1)
    elif mode == 3 and vanilla > 0 and spectator == vanilla and ticks == 0:
        record["welcomeMail"] = nbt.TAG_Byte(0)
    else:
        ambiguous[uid] = dict(name=entry.get("name"), mode=mode, playedTicks=ticks,
                              vanillaTicks=vanilla, spectatorTicks=spectator,
                              onlineTicks=active_ticks(entry.get("intervals", [])))


def review_welcome(players, ambiguous, output, review):
    if review:
        choices = json.loads(review.read_text(encoding="utf-8-sig"))
        if choices.keys() != ambiguous.keys():
            raise ValueError("Review UUIDs do not match this snapshot")
        for uid, evidence in ambiguous.items():
            choice = choices[uid].pop("letter", None)
            if choice not in ("new", "returning") or choices[uid] != evidence:
                raise ValueError(f"Missing decision or changed evidence for {uid}")
            players[uid]["welcomeMail"] = nbt.TAG_Byte(int(choice == "returning"))
    elif ambiguous:
        report = output.with_name("welcome-review.json")
        report.parent.mkdir(parents=True, exist_ok=True)
        with report.open("x", encoding="utf-8") as stream:
            json.dump({uid: dict(details, letter=None) for uid, details in ambiguous.items()},
                      stream, ensure_ascii=False, indent=2)
        raise ValueError(f"{len(ambiguous)} players require review in {report}. "
                         "Set letter to new or returning, then rerun with --welcome-review. No clock written.")


def prepare(world, logs, output, zone, pre16=None, review=None):
    if review and pre16 != "create-cn":
        raise ValueError("--welcome-review requires --pre16 create-cn")
    current = world / "data" / "trainresync_sponsorship.dat"
    if current.is_file():
        root = nbt.NBTFile(str(current))
        players = root["data"]["players"]
    else:
        root = nbt.NBTFile()
        version = nbt.NBTFile(str(world/"level.dat"))["Data"]["DataVersion"].value
        root["DataVersion"] = nbt.TAG_Int(version)
        root["data"] = nbt.TAG_Compound()
        players = nbt.TAG_Compound()
        root["data"]["players"] = players
    kept = len(players)
    # Always rebuild missing players from the full set of logs, never add archived totals.
    history = {}
    for path in sorted(logs.iterdir()):
        if path.name.endswith((".log", ".log.gz")) and not path.name.startswith("debug"):
            scan(path, history, zone)
    stats = player_files(world, "stats", ".json")
    advancements = player_files(world, "advancements", ".json")
    playerdata = player_files(world, "playerdata", ".dat")
    counts = Counter()
    now = int(datetime.now().timestamp() * 1000)
    ambiguous = {}
    ids = history.keys() | stats.keys() | advancements.keys() | playerdata.keys()
    if pre16 == "create-cn":
        ids.update(players.keys())
    for uuid in sorted(ids):
        if uuid in players and not pre16:
            continue
        saved = nbt.NBTFile(str(playerdata[uuid])) if uuid in playerdata else {}
        mode = saved["playerGameType"].value if "playerGameType" in saved else None
        # Use only a frozen pre-1.6 world. Online duration alone does not prove a game mode.
        released = pre16 and mode == {"create-cn": 0, "train-cn": 1}[pre16]
        if released:
            counts["released"] += 1
        legacy = saved.get("ForgeData", {}).get("PlayerPersisted", {}).get("trainresync:sponsorship", {})
        entry = history.get(uuid, {})
        spectator = legacy["spectatorTicks"].value if "spectatorTicks" in legacy else 0
        vanilla = 0
        if uuid in stats and (uuid not in players or pre16 == "create-cn"):
            custom = json.loads(stats[uuid].read_bytes()).get("stats", {}).get("minecraft:custom", {})
            vanilla = custom.get("minecraft:play_time", 0)
        if uuid not in players:
            dates = [now]
            if "firstSeen" in entry:
                dates.append(entry["firstSeen"])
            if "firstSeen" in legacy and legacy["firstSeen"].value > 0:
                dates.append(legacy["firstSeen"].value)
            if uuid in advancements:
                earned = advancement_time(advancements[uuid])
                if earned is not None:
                    dates.append(earned)
            ticks = vanilla
            if ticks > 0:
                counts["vanilla"] += 1
            else:
                ticks = active_ticks(entry.get("intervals", []))
                counts["logs" if ticks else "zero"] += 1
            record = nbt.TAG_Compound()
            record["firstSeen"] = nbt.TAG_Long(min(dates))
            record["playedTicks"] = nbt.TAG_Long(max(0, ticks - spectator))
            players[uuid] = record
        record = players[uuid]
        if released:
            record["pre16Released"] = nbt.TAG_Byte(1)
        if pre16 == "create-cn":
            classify_welcome(uuid, record, mode, vanilla, spectator, entry, ambiguous)

    if pre16 == "create-cn":
        review_welcome(players, ambiguous, output, review)

    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as dest:
        temp = Path(dest.name)
    try:
        root.write_file(filename=str(temp))
        os.replace(temp, output)
    finally:
        temp.unlink(missing_ok=True)
    print(f"{world.name}: {len(players)} players; kept {kept}; vanilla {counts['vanilla']}; "
          f"logs {counts['logs']}; no duration {counts['zero']}; pre-1.6 mode matches {counts['released']}; {output}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("world", type=Path, help="stopped world or a consistent snapshot")
    parser.add_argument("logs", type=Path, help="complete logs directory for that same server")
    parser.add_argument("output", type=Path, help="destination trainresync_sponsorship.dat")
    parser.add_argument("--utc-offset", type=int, default=8)
    parser.add_argument("--pre16", choices=("create-cn", "train-cn"),
                        help="inherit survival/creative access from the final pre-1.6 snapshot only")
    parser.add_argument("--welcome-review", type=Path, help="completed welcome-review.json for create-cn")
    args = parser.parse_args()
    if not (args.world/"level.dat").is_file():
        parser.error("world must contain level.dat")
    if args.output.name != "trainresync_sponsorship.dat":
        parser.error("output must be named trainresync_sponsorship.dat")
    if args.pre16 and args.output.resolve().is_relative_to(args.world.resolve()):
        parser.error("write the migrated file outside the original world")
    try:
        prepare(args.world, args.logs, args.output, timezone(timedelta(hours=args.utc_offset)),
                args.pre16, args.welcome_review)
    except (ValueError, FileExistsError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()

