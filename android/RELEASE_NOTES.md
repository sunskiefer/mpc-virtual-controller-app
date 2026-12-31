**The Force's whole panel on an Android tablet, over your own Wi-Fi.** By L'Cronx.

![Page 1: buttons and pads](https://raw.githubusercontent.com/sunskiefer/mpc-virtual-controller-app/v1.0.9/media/page-1-buttons-and-pads.jpg)
![Page 2: the Force's screen, Q-Links, data knob and slider](https://raw.githubusercontent.com/sunskiefer/mpc-virtual-controller-app/v1.0.9/media/page-2-screen-and-knobs.jpg)
![Page 3: the Force's screen with the buttons round it](https://raw.githubusercontent.com/sunskiefer/mpc-virtual-controller-app/v1.0.9/media/page-3-screen-and-keys.jpg)
![The MPE window](https://raw.githubusercontent.com/sunskiefer/mpc-virtual-controller-app/v1.0.9/media/mpe-window.jpg)

New since 1.0.7:

- **Page 3:** the Force's screen with its buttons round it. The small **KEYS** key in the corner opens it; the same key, now **PADS** or **KNOBS**, takes you back.
- **MPE under the pads:** slide a finger on a pad to bend and shape only that note. Hold SHIFT and press the left arrow to turn it on. It needs SurgeXXL 0.2.2 or later, which is not released yet; with anything else the pads play as before.
- **Bigger letters** on every key.
- **Licences:** the full texts for all third-party parts are now inside the app, among them mpc-addin-remote by Jacob Sabella, which the app's add-in on the Force is built on.

Installs over 1.0.7; your saved machines and passwords stay.

**What it needs:** Android 8 or later, on the same Wi-Fi as the Force. The screen works through Akai's Remote Screen with nothing installed. For the buttons, pads and knobs the app starts a small add-in on the Force over SSH; on a Force without MockbaMod it asks once to install it, and MPC restarts one time.

**Tested:** 1.0.7 on a real Force with a real tablet. 1.0.9 on emulated tablets against a stand-in Force; page 3 and MPE are not confirmed on a real Force yet.

**[Manual](https://github.com/sunskiefer/mpc-virtual-controller-app/blob/main/MANUAL.md)**
