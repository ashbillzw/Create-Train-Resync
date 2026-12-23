"""Offline migration regression. Run with python tools/test_prepare_sponsorship.py."""
from datetime import timezone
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
            for role, allowed in [(None, []), ("create-cn", ids[:1]), ("train-cn", ids[1:2])]:
                prepare(world, logs, output, timezone.utc, role)
                result = nbt.NBTFile(str(output))["data"]["players"]
                self.assertEqual([uid for uid in ids if "pre16Released" in result[uid]], allowed)
                self.assertIn(log_only, result)
                self.assertEqual({u for u in ids + [log_only] if "pre16Profile" in result[u]},
                                 set(ids) if role == "create-cn" else set())
                self.assertEqual(result[ids[0]]["firstSeen"].value, 12345)
                self.assertEqual([result[uid]["playedTicks"].value for uid in ids], [41, 1200, 0, 0])


if __name__ == "__main__":
    main()
