# WasherBug web app

Static HTML, CSS, and ES-module JavaScript simulation for Honors Living Community laundry rooms: Floor 1 (West), Floors 2–4 (East and West), and Floor 5 (East) — 8 rooms, 16 stacks, 32 machines.

## Running locally

Serve `GA7/demo-site` with any static HTTP server (ES modules require HTTP rather than `file://`):

```bash
# Option 1: Node
npx serve GA7/demo-site

# Option 2: Python 3
python -m http.server 8080 --directory GA7/demo-site
```

Then open the printed `http://localhost:...` address in a browser (phone viewport `390x844` or desktop).

The demo displays simulated machine data and in-browser notification banners. Use a sample phone number for claims. The form remembers it in local browser storage.

## Architecture

- `index.html` — Single-page shell with semantic landmarks and initial building overview markup.
- `css/app.css` — App layout, light/dark (`prefers-color-scheme`) tokens on top of `assets/system.css`, stacked machine units, sheets, and SMS banner.
- `js/sim.js` — Standalone simulated live feed (`createLaundryFeed()`). Kept separate from UI code so a real Wi-Fi/HTTP/WebSocket feed from the 16 Arduino Nano 33 IoT WasherBug nodes can replace it without changing `js/app.js`.
- `js/app.js` — Hash router (`#/`, `#/room/<floor>-<wing>`, `#/machine/<id>`), views, modal sheets, phone validation, SMS notification banner, `localStorage` room memory, and hidden recording controls.

## Hidden recording controls (keyboard only)

These shortcuts are never shown on the page and are ignored while typing in an input field:

| Key | Effect |
| --- | --- |
| `]` | Advances simulated time forward by **5 minutes** (updates all elapsed minute counters, triggers cycles that reach completion, and ticks down nudge cooldowns). |
| `D` | When a **running** machine is open in the Machine detail view, finishes it immediately (`Running → Done`). If you claimed it, the phone-style SMS done banner slides in right away. |
| `R` | Resets all 32 machines, claims, nudges, timers, and banners back to the initial late-afternoon seeded state. |

## 60-second recording script (Slide 5)

Start at `http://localhost:8080/` in a `390x844` mobile frame (or desktop browser). Press `R` right before starting the screen recording so the state is fresh.

1. **0:00–0:10 — Building overview (`#/`)**
   - Hold on the overview showing the building-wide free counts (`6 washers free · 6 dryers free`), the room picker, and floors 1 to 5 (Floor 1 West, Floors 2–4 East and West, Floor 5 East).
   - Scroll briefly down the floors to show free counts, waiting done loads, and Floor 1 West's offline stack, then scroll back to Floor 4.
2. **0:10–0:20 — Open Floor 4 East (`#/room/4-east`)**
   - Tap **Floor 4 East** (either the **Open Floor 4 East** button or the Floor 4 East room card).
   - Show Stack A (Dryer A `Done · 34 min` above Washer A `Free`) and Stack B (Dryer B `Running · 22 min` with the slow drum-spin animation above Washer B `Free`), plus the live `Updated N s ago` line.
3. **0:20–0:32 — Claim and start a free washer (`#/machine/4-east-washer-a`)**
   - Tap **Washer A** (`Free`).
   - Tap **Start and text me when done**.
   - Type the sample number `2025550142` into the mobile phone sheet and tap **Start and send text alert**.
   - Washer A switches to `Running · 0 min` with the spinning drum, **"You'll get a text when this finishes."**, and appears in the **Your laundry** strip at the top.
4. **0:32–0:42 — Trigger completion and SMS banner**
   - Press **`D`** on the keyboard.
   - Washer A flips immediately to `Done · 0 min` and the phone-style SMS banner slides down from the top:
     > *WasherBug: Washer A on Floor 4 East is done. Grab your laundry so the next person can use it.*
   - Pause 3–4 seconds so the banner is clearly readable, then tap its `×` button to dismiss.
5. **0:42–0:52 — Open a done dryer (`#/machine/4-east-dryer-a`)**
   - Tap **Dryer A** in the **Same stack (Stack A)** card right below (or go back to Floor 4 East and tap **Dryer A**, `Done · 34 min`).
   - Show the finished elapsed time (`Done · 34 min`, load still inside) and the **Nudge the owner** button with the private/rate-limited note below it.
6. **0:52–1:00 — Send a private nudge and show cooldown**
   - Tap **Nudge the owner**, then confirm **Send private nudge** in the sheet.
   - Hold on **"Nudge sent. They got a text."**, **"You can nudge again in 10 min"**, and the disabled **Nudge the owner** button to finish the clip.
