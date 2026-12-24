#!/usr/bin/env python3
"""TCP forwarder that delays each direction and counts its bytes (REND-05 test session).

A copy of the REGION-02 prototype's, which has a control port: a line "delay <ms> <jitter ms>" changes the delay at once.
"""

import argparse
import asyncio
import collections
import csv
import itertools
import os
import random
import time


class Meter:
    """Bytes per (second, connection, direction), written to a CSV once a second."""

    def __init__(self, path):
        os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
        new = not os.path.exists(path) or os.path.getsize(path) == 0
        self.file = open(path, "a", newline="")
        self.writer = csv.writer(self.file)
        if new:
            self.writer.writerow(["unix_second", "connection", "direction", "bytes", "delay_ms", "jitter_ms"])
        self.counts = collections.Counter()

    def add(self, connection, direction, size):
        self.counts[(int(time.time()), connection, direction)] += size

    def flush(self, delay_ms, jitter_ms, everything=False):
        now = int(time.time())
        for key in sorted(k for k in self.counts if everything or k[0] < now):
            self.writer.writerow([*key, self.counts.pop(key), delay_ms, jitter_ms])
        self.file.flush()


def release_time(now, previous, delay_ms, jitter_ms, rng=random):
    """When to forward data read at `now`: delay plus or minus jitter, never before earlier data."""
    wait = max(0.0, delay_ms + rng.uniform(-jitter_ms, jitter_ms)) / 1000.0
    return max(previous, now + wait)


async def pump(reader, writer, on_data, settings):
    loop = asyncio.get_running_loop()
    queue = asyncio.Queue()

    async def read():
        release = 0.0
        try:
            while data := await reader.read(65536):
                on_data(len(data))
                release = release_time(loop.time(), release, settings.delay_ms, settings.jitter_ms)
                queue.put_nowait((release, data))
        except ConnectionError:
            pass
        queue.put_nowait((release, None))

    async def write():
        while True:
            release, data = await queue.get()
            await asyncio.sleep(max(0.0, release - loop.time()))
            if data is None:
                break
            writer.write(data)
            await writer.drain()

    try:
        await asyncio.gather(read(), write())
    except ConnectionError:
        pass
    finally:
        writer.close()


async def serve(args, ready=None):
    meter = Meter(args.log)
    numbers = itertools.count(int(time.time()) % 100000)

    async def handle(client_reader, client_writer):
        number = next(numbers)
        try:
            server_reader, server_writer = await asyncio.open_connection(args.target_host, args.target)
        except OSError as error:
            print(f"cannot reach the server on port {args.target}: {error}", flush=True)
            client_writer.close()
            return
        print(f"connection {number} opened", flush=True)
        await asyncio.gather(
            pump(client_reader, server_writer, lambda n: meter.add(number, "to_server", n), args),
            pump(server_reader, client_writer, lambda n: meter.add(number, "to_client", n), args))
        print(f"connection {number} closed", flush=True)

    async def control(control_reader, control_writer):
        while line := await control_reader.readline():
            words = line.split()
            try:
                if len(words) != 3 or words[0] != b"delay":
                    raise ValueError(line)
                delay, jitter = float(words[1]), float(words[2])
            except ValueError:
                control_writer.write(b"error: expected delay <ms> <jitter ms>\n")
            else:
                args.delay_ms, args.jitter_ms = delay, jitter
                print(f"delay now {delay} ms, jitter {jitter} ms each way", flush=True)
                control_writer.write(b"ok\n")
            await control_writer.drain()
        control_writer.close()

    # The game resolves "localhost" to ::1 first on this machine, so listen on both loopback addresses;
    # with IPv4 only, a client typing localhost:<port> was refused.
    # IPv4 first, so that "--listen 0" picks one port and the IPv6 socket can reuse it.
    server = await asyncio.start_server(handle, "127.0.0.1", args.listen)
    port = server.sockets[0].getsockname()[1]
    try:
        server6 = await asyncio.start_server(handle, "::1", port)
    except OSError:
        server6 = None  # no IPv6 loopback, or the port is taken there
    print(f"listening on {port}, forwarding to {args.target}, "
          f"delay {args.delay_ms} ms, jitter {args.jitter_ms} ms each way", flush=True)
    control_server = await asyncio.start_server(control, "127.0.0.1", args.control)
    control_port = control_server.sockets[0].getsockname()[1]
    if ready is not None:
        ready.set_result((port, control_port))
    try:
        async with server:
            while True:
                await asyncio.sleep(1)
                meter.flush(args.delay_ms, args.jitter_ms)
    finally:
        control_server.close()
        if server6 is not None:
            server6.close()
        meter.flush(args.delay_ms, args.jitter_ms, everything=True)
        meter.file.close()


def parser():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--listen", type=int, default=25566)
    p.add_argument("--control", type=int, default=25567)
    p.add_argument("--target", type=int, default=25565)
    p.add_argument("--target-host", default="127.0.0.1")
    p.add_argument("--delay-ms", type=float, default=0)
    p.add_argument("--jitter-ms", type=float, default=0)
    p.add_argument("--log", default="proxy.csv")
    return p


if __name__ == "__main__":
    try:
        asyncio.run(serve(parser().parse_args()))
    except KeyboardInterrupt:
        pass
