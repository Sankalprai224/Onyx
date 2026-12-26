# Onyx wire protocol (v1)

UDP, port 7777, one datagram = one packet, little endian, always 25 bytes.

| Bytes  | Field                                                         |
|--------|---------------------------------------------------------------|
| 0      | magic `0xA7`                                                   |
| 1      | type: `1` state, `2` ping, `3` pong, `4` rumble                |
| 2..3   | sequence number (u16, wraps)                                   |
| 4..5   | buttons, XInput bit layout (state)                             |
| 6, 7   | left, right trigger 0..255 (state)                             |
| 8..15  | LX, LY, RX, RY as i16, Y up positive (state)                   |
| 16     | controller slot 0..3                                           |
| 17..24 | first 8 bytes of HMAC-SHA256(key, bytes 0..16)                 |

For ping and pong, bytes 4..11 carry an opaque client timestamp that the receiver echoes
unchanged. `key = SHA-256("padlink-v1:" + CODE)` where CODE is the 8 character pairing code
without dashes, upper case.

**State is a snapshot, not a delta.** Every state packet carries the whole controller, so a lost
packet costs nothing once the next one arrives. The phone sends a packet on every change, repeats it
4 ms and 12 ms later, and sends one 20 times a second even when idle.

**Ordering.** The receiver applies a state packet only if its sequence number is newer than the last
one (wrap-aware), so reordered packets never overwrite a newer state. A packet from a new source
address starts a fresh sequence.

**Safety.** Packets that fail the MAC are dropped silently. If a slot hears nothing for a second the
receiver releases every button. Packets are signed, not encrypted: someone who can watch the network
can see the inputs but cannot forge any.

XInput button bits: `0x0001` up, `0x0002` down, `0x0004` left, `0x0008` right, `0x0010` start,
`0x0020` back, `0x0040` L3, `0x0080` R3, `0x0100` LB, `0x0200` RB, `0x1000` A, `0x2000` B,
`0x4000` X, `0x8000` Y.

## Discovery (UDP 7778)

So nobody has to type an address on a shared network, the phone broadcasts a query and every
receiver answers it directly to the phone:

| Direction | Bytes |
|-----------|-------|
| query (phone to broadcast) | `'P' 'L' 'Q' 1` |
| answer (PC to phone)       | `'P' 'L' 'A' 1`, receiver id (8 bytes), controller port (u16 LE), name length (u8), name (UTF-8) |

The answer holds no secret. Connecting still needs the pairing code, because every controller packet
is signed with it. The phone remembers the code per receiver id, so a paired PC connects with no
input at all the next time it is found. Over Burrow (or any routed network) broadcasts do not travel,
so the address is typed once instead.

## Rumble (PC to phone)

When a game sets the virtual controller's vibration motors, the PC sends a type `4` packet to the phone's
address: same 25-byte frame and MAC, slot in byte 16, large motor strength in byte 6 and small motor in
byte 7 (0..255). The PC repeats it ten times a second while any motor is on, and for a second after it
stops, so a lost packet only delays the change. The phone plays each packet as a 300 ms pulse, so if the
packets stop the vibration ends on its own.

## One-tap pairing

While the receiver's pairing window is open (15 minutes after the very first run, or 3 minutes after *Pair new device*),
its discovery answer is followed by `'K'`, code length (u8) and the pairing code in ASCII. Old phones ignore the extra bytes.
The window closes as soon as a packet signed with the code arrives. Outside the window the answer never contains the code.

## Racing telemetry (type 5)

PC to phone, while a game on the PC sends racing data to a local UDP port (5300 Forza, 20777 F1, 4444 OutGauge). Same
25-byte signed layout: speed km/h u16 (bytes 4..5), gear i8 (6), shift light 0..255 (7), rpm/10 i16 (8..9), max rpm/10 i16
(10..11), kerb u8 (12) and slip u8 (13). Only packets from the PC itself are read.
