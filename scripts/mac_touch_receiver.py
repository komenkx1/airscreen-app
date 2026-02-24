#!/usr/bin/env python3
import argparse
import signal
import socket
import struct
import sys
from dataclasses import dataclass

try:
  import AppKit
  import Quartz
except ImportError:
  print("Missing dependency: pyobjc (AppKit, Quartz). Install with: pip3 install pyobjc", file=sys.stderr)
  sys.exit(1)

PACKET = struct.Struct("!BBHffI")
EVENT_DOWN = 0
EVENT_MOVE = 1
EVENT_UP = 2

RUNNING = True


@dataclass
class DisplayRect:
  x: float
  y: float
  width: float
  height: float


def _clamp01(value: float) -> float:
  return max(0.0, min(1.0, value))


def get_display_rect(display_index: int) -> DisplayRect:
  screens = list(AppKit.NSScreen.screens())
  if not screens:
    raise RuntimeError("No active display found")
  if display_index < 0 or display_index >= len(screens):
    raise RuntimeError(f"display index {display_index} out of range (0..{len(screens)-1})")

  frame = screens[display_index].frame()
  return DisplayRect(
    x=float(frame.origin.x),
    y=float(frame.origin.y),
    width=float(frame.size.width),
    height=float(frame.size.height),
  )


def to_cg_point(rect: DisplayRect, normalized_x: float, normalized_y: float):
  x = rect.x + _clamp01(normalized_x) * rect.width
  y = rect.y + (1.0 - _clamp01(normalized_y)) * rect.height
  return Quartz.CGPoint(x, y)


def post_mouse_event(event_type: int, point, mouse_down: bool) -> bool:
  if event_type == EVENT_DOWN:
    cg_event_type = Quartz.kCGEventLeftMouseDown
    mouse_down = True
  elif event_type == EVENT_MOVE:
    cg_event_type = Quartz.kCGEventLeftMouseDragged if mouse_down else Quartz.kCGEventMouseMoved
  elif event_type == EVENT_UP:
    cg_event_type = Quartz.kCGEventLeftMouseUp
    mouse_down = False
  else:
    return mouse_down

  event = Quartz.CGEventCreateMouseEvent(
    None,
    cg_event_type,
    point,
    Quartz.kCGMouseButtonLeft,
  )
  Quartz.CGEventPost(Quartz.kCGHIDEventTap, event)
  return mouse_down


def handle_signal(_signum, _frame):
  global RUNNING
  RUNNING = False


def run_server(host: str, port: int, display_index: int):
  global RUNNING
  display_rect = get_display_rect(display_index)
  print(f"Touch receiver listening on udp://{host}:{port} -> display[{display_index}] {display_rect}")
  print("Grant Accessibility permission to your terminal/python process in System Settings > Privacy & Security.")

  sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
  sock.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 1024 * 1024)
  sock.bind((host, port))
  sock.settimeout(0.5)

  mouse_down = False
  while RUNNING:
    try:
      data, _ = sock.recvfrom(256)
    except socket.timeout:
      continue

    if len(data) < PACKET.size:
      continue

    version, event_type, _, normalized_x, normalized_y, _ = PACKET.unpack_from(data)
    if version != 1:
      continue

    point = to_cg_point(display_rect, normalized_x, normalized_y)
    mouse_down = post_mouse_event(event_type, point, mouse_down)

  sock.close()


def main():
  parser = argparse.ArgumentParser(description="Low-latency UDP touch receiver for macOS cursor control")
  parser.add_argument("--host", default="0.0.0.0", help="Bind host")
  parser.add_argument("--port", type=int, default=33335, help="UDP listen port")
  parser.add_argument("--display-index", type=int, default=0, help="Target NSScreen index")
  args = parser.parse_args()

  signal.signal(signal.SIGINT, handle_signal)
  signal.signal(signal.SIGTERM, handle_signal)

  run_server(args.host, args.port, args.display_index)


if __name__ == "__main__":
  main()
