# Force Virtual Controller for Android: manual

Version 1.0.9, by L'Cronx

- [1. What you need](#1-what-you-need)
- [2. Install the app](#2-install-the-app)
- [3. Connect](#3-connect)
- [4. The passwords](#4-the-passwords)
- [5. Page 1: buttons and pads](#5-page-1-buttons-and-pads)
- [6. Page 2: screen, Q-Links, data knob and slider](#6-page-2-screen-q-links-data-knob-and-slider)
- [7. Page 3: the screen with the buttons round it](#7-page-3-the-screen-with-the-buttons-round-it)
- [8. MPE under the pads](#8-mpe-under-the-pads)
- [9. The menu](#9-the-menu)
- [10. Playing with a phone's hotspot](#10-playing-with-a-phones-hotspot)
- [11. If something does not work](#11-if-something-does-not-work)
- [12. Update or remove](#12-update-or-remove)

## 1. What you need

- An Android tablet or phone with Android 8 or later. The pages are made for 16:10 tablets; other sizes show the same page, scaled.
- An Akai Force, Force 2, or an MPC (screen and touch only), on the **same Wi-Fi** as the tablet.

| Your machine | Screen and touch | Buttons, pads, Q-Links, lights |
| --- | --- | --- |
| Force with modded firmware and SSH on (MockbaMod or another), 3.9 or later | yes | yes |
| Force 2 on the R1 | yes | yes |
| Stock Force or MPC, 3.10.1 or later | yes | not yet |

**For the best picture, turn on Remote Screen:** Preferences > Enhancements on firmware 3.10.1 or later. A modded Force without Remote Screen also works, with a slower picture.

## 2. Install the app

1. On the tablet, open the [latest release](https://github.com/sunskiefer/mpc-virtual-controller-app/releases/latest) and tap the file that ends in `.apk`.
2. Open the downloaded file. If Android asks, allow your browser to install apps.
3. Tap **Install**, then **Open**.

## 3. Connect

![The start list](media/start-list.jpg)

1. Turn on the Force and wait until it has started.
2. Tap **Find my Force**. The app looks through your Wi-Fi and adds what it finds to the list.
3. Tap the green name to connect.

If you know the address, tap **Add by address** instead. It is in the Force's network settings: four numbers with dots.

You can save several machines. **Edit** changes the name or address, or removes one from the list. Next time, the app connects to the last one by itself. If its address has changed, the app looks for it again.

**A Force without MockbaMod: first-time setup**

![First-time setup](media/first-time-setup.jpg)

The buttons need a small add-in on the Force. The app asks before it installs it, and MPC restarts once. **Save your project first.**

## 4. The passwords

You may see two questions. Each is asked once and remembered on the tablet.

| The app asks for | What it is |
| --- | --- |
| **Remote Screen password** | The one the Force shows in its Remote Screen settings, the same as for Akai's own viewer. It gives you the screen. |
| **Root password** ("buttons and pads") | The password of the user `root`, for logging in over SSH. It gives you the buttons, pads and knobs. Many modded machines have none; then nothing is asked. |

If you do not know the root password, tap **Cancel**: the screen and touch still work.

## 5. Page 1: buttons and pads

![Page 1](media/page-1-buttons-and-pads.jpg)

All buttons and the 64 pads, in the order of the real panel. The lights and pad colours are the Force's own, live. A dim pad is dim on the Force too.

- A pad or button acts the moment your finger lands and holds until you lift it.
- **Two at once:** hold SHIFT with one finger and press another button with the next. The same goes for SELECT, EDIT, COPY, DELETE and the rest.
- Play as many pads together as your tablet can feel fingers.
- **Force 2:** hold SHIFT and press CLIP to open the plugin view of the track you selected last.

## 6. Page 2: screen, Q-Links, data knob and slider

![Page 2](media/page-2-screen-and-knobs.jpg)

**Press a volume button on the tablet, up or down, to change between pages 1 and 2.**

- **Screen:** touch it as you would on the Force, also with several fingers.
- **Q-Links:** put a finger on a knob and drag **up or right** for more, **down or left** for less. The name and value above it are the Force's own.
- **Data knob** (the large one): works the same way.
- **A/B slider:** drag it. When you move the real one on the Force, this one follows where the machine reports it.

## 7. Page 3: the screen with the buttons round it

![Page 3](media/page-3-screen-and-keys.jpg)

The Force's screen, with the buttons round it, so you can change views without leaving the screen.

- Open it with the small **KEYS** key in the corner of page 1 or 2. The volume buttons do not open it.
- The key in the corner takes you back to the page you came from. A volume button also leaves it.

## 8. MPE under the pads

![The MPE window](media/mpe-window.jpg)

With MPE on, each finger bends and shapes only its own note. The Force still decides the notes, scale, octave and track.

**You need** [SurgeXXL](https://github.com/sunskiefer/SurgeXXL) **0.2.2 or later** on a track. It is not released yet; with older versions, or any other instrument, the pads play as normal pads.

1. Load SurgeXXL on the track you play, and put the Force in **NOTE** mode.
2. On page 1, hold **SHIFT** and press the **left arrow**. The MPE window opens.
3. Turn **MPE** on and press **DONE**.
4. Press a pad and slide without lifting:

| Slide | What it does |
| --- | --- |
| **Stay in the middle** | The note, with aftertouch if your tablet can feel how hard you press |
| **Up / down** | Pitch up / down |
| **Left / right** | The sound you picked for that side in **MAP** |
| **Diagonal** | Both together |

You can slide past the edge of the pad; it stays that pad's note until you lift.

**MAP:** pick what the left and the right side control, how far it goes, and whether it goes up or down. **AS THE PATCH** leaves it to the sound itself. Choices the loaded sound does not use are greyed out.

**Recording:** turn on **RECORD TO MIDI TRACK**. On a MIDI track, choose **MPE Pads** as the input (all channels) and **MPE In** as the output. The track SurgeXXL is on must not listen to **MPE Pads**, or notes can sound twice.

This part is new and not confirmed on a real Force yet.

## 9. The menu

![The menu](media/menu.jpg)

Press Android's **Back**. If you see no Back button, swipe in from the edge of the screen first.

- **Back to the controller**
- **My Forces:** the start list, to change machine or edit one
- **Remove the controller from the Force:** only shown when the add-in is installed there
- **Close the app**

## 10. Playing with a phone's hotspot

1. Turn on the hotspot on your phone.
2. Connect both the Force and the tablet to it.
3. Open the app. The Force has a new address there; the app looks for it by itself. If it does not find it, tap **Find my Force**.

The hotspot needs no internet and the app uses no mobile data. A machine with a fixed address for your home network may not be reachable on the hotspot.

## 11. If something does not work

| What you see | What to do |
| --- | --- |
| **No Force or MPC answered** | Check that the Force is on and on the same Wi-Fi. Guest networks often keep devices apart; use the normal one. Then try **Add by address**. |
| **Nothing answered at that address** | The address has probably changed. Look it up on the Force, or tap **Find my Force**. |
| **Remote Screen is off, using the slower picture** | Turn on Remote Screen on the Force. The app changes over by itself. |
| **The buttons and pads on this page do not reach this machine** | SSH is off there, or it is a stock machine. The screen and touch on page 2 work. |
| **That password was not right** | For the screen, read it again in the Force's Remote Screen settings. For the buttons, it is the root password, a different one. |
| **This tablet is not on Wi-Fi** | Turn Wi-Fi on. The app never uses mobile data. |
| **The connection dropped** | Wait a moment, it connects again by itself. |
| **Sliding on a pad does nothing** | SurgeXXL 0.2.2 or later must be loaded in the project, and MPE turned on (SHIFT + left arrow). |
| **The buttons stop when the PC version starts** | Only one of them can start the add-in at a time on a MockbaMod Force. Close the one you do not need. |

## 12. Update or remove

- **Update:** install the newer APK over the old one. Your machines and passwords stay.
- **Remove:** first use **Remove the controller from the Force** in the menu, if it is there. MPC restarts. Then uninstall the app on the tablet as usual.

**Privacy:** the app talks only to your Force, on your own network. Addresses and passwords stay on the tablet.

Questions or a problem? Open an [issue](https://github.com/sunskiefer/mpc-virtual-controller-app/issues) and say what you pressed, what happened, and which machine and firmware you have. Leave out addresses and passwords.
