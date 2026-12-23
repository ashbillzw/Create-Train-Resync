"""Offline migration regression. Run with python tools/test_prepare_sponsorship.py."""
from datetime import timezone
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase, main
from uuid import UUID

from nbt import nbt
from prepare_sponsorship import prepare


class MigrationTest(TestCase):
    def test_preserve_access_without_adding_time(self):
        with TemporaryDirectory() as work:
            root = Path(work)
            world = root / "world"
            logs = root / "logs"
            for folder in (world / "playerdata", world / "data", logs):
                folder.mkdir(parents=True)
            ids = [str(UUID(int=i + 1)) for i in range(4)]
            for mode, uuid in enumerate(ids):
                player = nbt.NBTFile()
                player["playerGameType"] = nbt.TAG_Int(mode)
                player.write_file(str(world / "playerdata" / f"{uuid}.dat"))
            clock = nbt.NBTFile()
            clock["data"] = nbt.TAG_Compound()
            players = nbt.TAG_Compound()
            clock["data"]["players"] = players
            players[ids[0]] = nbt.TAG_Compound()
            players[ids[0]]["playedTicks"] = nbt.TAG_Long(41)
            players[ids[0]]["firstSeen"] = nbt.TAG_Long(12345)
            filename = "trainresync_sponsorship.dat"
            clock.write_file(str(world / "data" / filename))
            session = (f"[01Dec2026 10:00:00] [User Authenticator #1/INFO]: UUID of player A is {ids[1]}\n"
                       "[01Dec2026 10:00:00] [Server thread/INFO]: A[/127.0.0.1:1] logged in with entity id 1 at (0,0,0)\n"
                       "[01Dec2026 10:01:00] [Server thread/INFO]: A left the game\n")
            (logs / "latest.log").write_text(session * 2, encoding="utf-8")
            log_only = str(UUID(int=5))
            (logs / "other.log").write_text(session.replace(ids[1], log_only), encoding="utf-8")
            output = root / filename
            for role, allowed in [(None, []), ("train-cn", ids[1:2]), ("create-cn", ids[:1])]:
                review = None
                if role == "create-cn":
                    output.unlink()
                    with self.assertRaisesRegex(ValueError, "require review"):
                        prepare(world, logs, output, timezone.utc, role)
                    self.assertFalse(output.exists())
                    review = root / "welcome-review.json"
                    choices = json.loads(review.read_text(encoding="utf-8"))
                    self.assertEqual(set(choices), set(ids[1:] + [log_only]))
                    self.assertEqual(choices[log_only]["onlineTicks"], 1200)
                    with self.assertRaisesRegex(ValueError, "Missing decision"):
                        prepare(world, logs, output, timezone.utc, role, review)
                    for uid in choices:
                        choices[uid]["letter"] = "returning" if uid == ids[2] else "new"
                    review.write_text(json.dumps(choices), encoding="utf-8")
                prepare(world, logs, output, timezone.utc, role, review)
                result = nbt.NBTFile(str(output))["data"]["players"]
                self.assertEqual([uid for uid in ids if "pre16Released" in result[uid]], allowed)
                self.assertIn(log_only, result)
                if role == "create-cn":
                    self.assertEqual([result[u]["welcomeMail"].value for u in ids + [log_only]], [1, 0, 1, 0, 0])
                    choices[ids[1]]["playedTicks"] += 1
                    review.write_text(json.dumps(choices), encoding="utf-8")
                    with self.assertRaisesRegex(ValueError, "changed evidence"):
                        prepare(world, logs, output, timezone.utc, role, review)
                else:
                    self.assertFalse(any("welcomeMail" in result[u] for u in result.keys()))
                self.assertEqual(result[ids[0]]["firstSeen"].value, 12345)
                self.assertEqual([result[uid]["playedTicks"].value for uid in ids], [41, 1200, 0, 0])

    def test_spectator_admin_and_existing_receipt(self):
        with TemporaryDirectory() as work:
            root = Path(work)
            world = root / "world"
            for folder in ("stats", "playerdata", "data", "logs"):
                (world / folder).mkdir(parents=True)
            spectator, admin, sent = [str(UUID(int=i)) for i in range(1, 4)]
            profile = nbt.NBTFile()
            profile["playerGameType"] = nbt.TAG_Int(3)
            legacy = profile
            for key in ("ForgeData", "PlayerPersisted", "trainresync:sponsorship"):
                legacy[key] = nbt.TAG_Compound()
                legacy = legacy[key]
            legacy["spectatorTicks"] = nbt.TAG_Long(41000)
            profile.write_file(str(world / "playerdata" / f"{spectator}.dat"))
            (world / "stats" / f"{spectator}.json").write_text(
                '{"stats":{"minecraft:custom":{"minecraft:play_time":41000}}}', encoding="utf-8")
            clock = nbt.NBTFile()
            clock["data"] = nbt.TAG_Compound()
            players = nbt.TAG_Compound()
            clock["data"]["players"] = players
            for uid in (admin, sent):
                players[uid] = nbt.TAG_Compound()
                players[uid]["firstSeen"] = nbt.TAG_Long(12345)
                players[uid]["playedTicks"] = nbt.TAG_Long(0)
            players[admin]["adminReleased"] = nbt.TAG_Byte(1)
            players[sent]["welcomeMail"] = nbt.TAG_Byte(2)
            output = root / "trainresync_sponsorship.dat"
            clock.write_file(str(world / "data" / output.name))
            prepare(world, world / "logs", output, timezone.utc, "create-cn")
            result = nbt.NBTFile(str(output))["data"]["players"]
            self.assertEqual([result[u]["welcomeMail"].value for u in (spectator, admin, sent)], [0, 1, 2])
            self.assertEqual(result[spectator]["playedTicks"].value, 0)


if __name__ == "__main__":
    main()
