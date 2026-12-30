# mpc-virtual-controller-app
View your akai force or mpc on a tablet/phone (optimised for tablets).

**Force Virtual Controller for Android 1.0.7** (test version): the Akai Force's whole panel on an Android tablet, over your own Wi-Fi. Made for the Force; other MPCs are not supported yet.

![Page 1: buttons and pads](media/page-1-buttons-and-pads.jpg)
![Page 2: the Force's screen, Q-Links, data knob and slider](media/page-2-screen-and-knobs.jpg)

- **Page 1:** every button and the 64 pads in the order of the real panel, with live lights and pad colours.
- **Page 2:** the Force's screen (touch it with several fingers), the 8 Q-Links with names and values, the data knob and the A/B slider.
- **The volume buttons turn the page.** Android's Back opens the menu.

## Use it
1. Download the APK from [Releases](https://github.com/sunskiefer/mpc-virtual-controller-app/releases) on the tablet, open it and allow the installation.
2. Put the tablet and the Force on the same Wi-Fi. A phone's hotspot works too.
3. Tap **Find my Force**, or **Add by address**, then tap your Force.

There is nothing to set up. If a machine has a password, the app asks for it once.

Hold a pad or button as long as you want it held; hold SHIFT with one finger and press another button with the next. Q-Links and the data knob: hold and drag up or right for more, down or left for less.

## What the Force needs
- SSH switched on (MockbaMod or another modded firmware).
- For a fast picture: Remote Screen on. Without it the app uses a slower picture.
- A Force without MockbaMod asks once to install the controller and restart MPC. It can be removed from the app's menu.

## Privacy
The app talks to your Force and to nothing else. It accepts only local addresses, uses only Wi-Fi (or a cable), never mobile data, and has no ads, statistics, crash reports or update checks. Your Force's address and password stay on the tablet and are left out of Android's backup.

## Tested
On emulated tablets (Android 9, 13 and 14; 2560 x 1600 and 1920 x 1200) against a stand-in Force: every control, several fingers, the screen, first-time setup, reconnecting, and that nothing leaves the local network. The login was also tested against a real OpenSSH server. **Not yet confirmed on a real tablet with a real Force.**

Needs Android 8 or later.

## Changes
- **1.0.7:** no SSH key file any more; a password is asked for once, only where there is one; local addresses and Wi-Fi only.
- **1.0.6:** first Android version.

## Licence and credits
MIT, see [LICENSE](LICENSE). Built on [MPC Virtual Controller](https://github.com/leirrhea/mpc-virtual-controller) by Leirrhea and [mpc-addin-remote](https://github.com/jacob-sabella/mpc-addin-remote) by jacob-sabella. Third-party parts: [THIRD_PARTY.txt](THIRD_PARTY.txt), [android/THIRD_PARTY-ANDROID.txt](android/THIRD_PARTY-ANDROID.txt). The Windows and Mac versions are in [mpc-virtual-controller](https://github.com/sunskiefer/mpc-virtual-controller). Unofficial; "Akai", "Force" and "MPC" are their owners' marks.
