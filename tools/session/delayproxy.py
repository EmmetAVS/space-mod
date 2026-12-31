"""Forwards the clients' connections, delays each direction and counts the bytes. Each client has a port of its own.

It runs in a thread of the launcher. A line "delay <ms> <jitter ms>" to the control port changes the delay at once.
"""
import asyncio
import collections
import random
import threading


def release_time(now, previous, delay_ms, jitter_ms, rng=random):
    """When to forward data read at `now`: delay plus or minus jitter, never before earlier data."""
    wait = max(0.0, delay_ms + rng.uniform(-jitter_ms, jitter_ms)) / 1000.0
    return max(previous, now + wait)


class Proxy:
    """`record(player, direction, bytes, delay_ms, jitter_ms)` is called once a second for each open direction."""

    def __init__(self, target, players, delay_ms=0, jitter_ms=0, record=lambda *row: None):
        self.target, self.players, self.record = target, players, record
        self.delay_ms, self.jitter_ms = delay_ms, jitter_ms
        self.ports, self.control = {}, None
        self.counts = collections.Counter()
        self.open = collections.Counter()
        self.ready = threading.Event()
        self.loop = asyncio.new_event_loop()
        self.thread = threading.Thread(target=self._run, name="delay-proxy", daemon=True)

    def start(self):
        self.thread.start()
        if not self.ready.wait(10):
            raise RuntimeError("the delay proxy did not start")
        return self

    def stop(self):
        if self.thread.is_alive():
            self.loop.call_soon_threadsafe(self.stopping.set)
            self.thread.join(5)

    def _run(self):
        asyncio.set_event_loop(self.loop)
        self.stopping = asyncio.Event()
        try:
            self.loop.run_until_complete(self._serve())
        finally:
            left = asyncio.all_tasks(self.loop)
            for task in left:
                task.cancel()
            self.loop.run_until_complete(asyncio.gather(*left, return_exceptions=True))
            self.loop.close()

    async def _serve(self):
        servers = []
        for player in self.players:
            server = await asyncio.start_server(
                lambda r, w, player=player: self._client(player, r, w), "127.0.0.1", 0)
            self.ports[player] = server.sockets[0].getsockname()[1]
            servers.append(server)
        control = await asyncio.start_server(self._control, "127.0.0.1", 0)
        self.control = control.sockets[0].getsockname()[1]
        self.ready.set()
        while not self.stopping.is_set():
            try:
                await asyncio.wait_for(self.stopping.wait(), 1)
            except asyncio.TimeoutError:
                pass
            self._flush()
        for server in [*servers, control]:
            server.close()

    def _flush(self):
        for player in self.players:
            for direction in ("to_server", "to_client"):
                count = self.counts.pop((player, direction), 0)
                if count or self.open[player]:
                    self.record(player, direction, count, self.delay_ms, self.jitter_ms)

    async def _client(self, player, reader, writer):
        try:
            server_reader, server_writer = await asyncio.open_connection("127.0.0.1", self.target)
        except OSError:
            writer.close()  # the server is down, as during a restart; the client tries again
            return
        self.open[player] += 1
        try:
            await asyncio.gather(self._pump(reader, server_writer, (player, "to_server")),
                                 self._pump(server_reader, writer, (player, "to_client")))
        finally:
            self.open[player] -= 1

    async def _pump(self, reader, writer, key):
        queue = asyncio.Queue()

        async def read():
            release = 0.0
            try:
                while data := await reader.read(65536):
                    self.counts[key] += len(data)
                    release = release_time(self.loop.time(), release, self.delay_ms, self.jitter_ms)
                    queue.put_nowait((release, data))
            except (ConnectionError, OSError):
                pass
            queue.put_nowait((release, None))

        async def write():
            while True:
                release, data = await queue.get()
                wait = release - self.loop.time()
                if wait > 0:
                    await asyncio.sleep(wait)
                if data is None:
                    return
                writer.write(data)
                await writer.drain()

        try:
            await asyncio.gather(read(), write())
        except (ConnectionError, OSError):
            pass
        finally:
            writer.close()

    async def _control(self, reader, writer):
        try:
            await self._obey(reader, writer)
        except (ConnectionError, OSError):
            pass  # whoever asked does not wait for the answer
        finally:
            writer.close()

    async def _obey(self, reader, writer):
        while line := await reader.readline():
            words = line.split()
            try:
                if len(words) != 3 or words[0] != b"delay":
                    raise ValueError
                self.delay_ms, self.jitter_ms = float(words[1]), float(words[2])
                writer.write(b"ok\n")
            except ValueError:
                writer.write(b"error: expected delay <ms> <jitter ms>\n")
            await writer.drain()
