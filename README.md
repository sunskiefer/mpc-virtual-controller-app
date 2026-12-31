# mpc-virtual-controller-app
View your akai force or mpc on a tablet/phone (optimised for tablets).

**Force Virtual Controller for Android 1.0.9** by **L'Cronx**: the Akai Force's whole panel on an Android tablet, over your own Wi-Fi. Made for the Force; other MPCs get the screen and touch.

![Page 1: buttons and pads](media/page-1-buttons-and-pads.jpg)
![Page 2: the Force's screen, Q-Links, data knob and slider](media/page-2-screen-and-knobs.jpg)
![Page 3: the Force's screen with the buttons round it](media/page-3-screen-and-keys.jpg)
![The MPE window](media/mpe-window.jpg)

- **Page 1:** every button and the 64 pads in the order of the real panel, with live lights and pad colours.
- **Page 2:** the Force's screen (touch it with several fingers), the 8 Q-Links with names and values, the data knob and the A/B slider.
- **Page 3, new:** the Force's screen with its buttons round it. The small **KEYS** key in the corner of page 1 or 2 opens it. On page 3 that key says **PADS** or **KNOBS** and takes you back.
- **MPE under the pads, new:** slide a finger on a pad to bend and shape that one note. Hold SHIFT and press the left arrow to open its window. It needs [SurgeXXL](https://github.com/sunskiefer/SurgeXXL) 0.2.2 or later, which is not released yet. See the [manual](MANUAL.md#8-mpe-under-the-pads).
- **The volume buttons change between pages 1 and 2.** Android's Back opens the menu.

**[Read the manual](MANUAL.md)**

## Use it
1. Download the APK from [Releases](https://github.com/sunskiefer/mpc-virtual-controller-app/releases) on the tablet, open it and allow the installation.
2. Put the tablet and the Force on the same Wi-Fi. A phone's hotspot works too.
3. Tap **Find my Force**, or **Add by address**, then tap your Force.

The app asks once for the **Remote Screen password**, the same one Akai's own viewer uses, and you see and touch the machine's screen. The buttons, pads and knobs connect by themselves in the background.

Hold a pad or button as long as you want it held; hold SHIFT with one finger and press another button with the next. Q-Links and the data knob: hold and drag up or right for more, down or left for less.

## What works on which machine
| | Screen and touch | Buttons, pads, Q-Links, lights |
| --- | --- | --- |
| Any Force or MPC with Remote Screen on (Preferences > Enhancements, firmware 3.10.1 or later) | yes | see below |
| Force with SSH on (MockbaMod or another modded firmware, 3.9 or later) | yes, with Remote Screen; else a slower picture | yes |
| Force 2 on the R1 | yes | yes |

Akai's Remote Screen carries only the screen and touch. The screen needs nothing installed. The buttons, pads and knobs need a small add-in on the Force, which the app starts over SSH. On a Force without MockbaMod the app asks once to install it, and MPC restarts one time; it can be removed from the app's menu. The panel page is the Force's; MPC models have no page of their own yet.

## Privacy
The app talks to your Force and to nothing else. It accepts only local addresses, uses only Wi-Fi (or a cable), never mobile data, and has no ads, statistics, crash reports or update checks. Your Force's address and password stay on the tablet and are left out of Android's backup.

## Tested
**On a real Force** (modded firmware) with a real Android tablet: 1.0.7 with everything it has. What is new in 1.0.9, MPE above all, is not confirmed on a real Force yet.

Every version, this one too, on emulated tablets (Android 9, 13 and 14; 2560 x 1600 and 1920 x 1200) against a stand-in Force, including that nothing leaves the local network. Stock machines (screen and touch only) have so far been tested only with the stand-in.

Needs Android 8 or later.

## Changes
- **1.0.9:** page 3, the screen with the buttons round it; MPE under the pads; bigger letters on every key; the full licence texts of all third-party parts are inside the app. (1.0.8 was a test build, never released.)
- **1.0.7:** no SSH key file any more; connects like Akai's viewer, with the address and the Remote Screen password, and works with stock machines that way; local addresses and Wi-Fi only.
- **1.0.6:** first Android version.

## Licence and credits
MIT, see [LICENSE](LICENSE). Android app by L'Cronx. Built on [MPC Virtual Controller](https://github.com/leirrhea/mpc-virtual-controller) by Leirrhea and [mpc-addin-remote](https://github.com/jacob-sabella/mpc-addin-remote) by Jacob Sabella: the add-in on the Force is a modified build of it. Third-party parts: [THIRD_PARTY.txt](THIRD_PARTY.txt), [android/THIRD_PARTY-ANDROID.txt](android/THIRD_PARTY-ANDROID.txt). The Windows and Mac versions are in [mpc-virtual-controller](https://github.com/sunskiefer/mpc-virtual-controller). Unofficial; "Akai", "Force" and "MPC" are their owners' marks.
