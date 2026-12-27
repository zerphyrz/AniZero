# Anime vault on an OPPO Reno4 F

Turns the phone into a small NAS: AniZero shares your anime in the Wi-Fi, ZeroTorrent downloads it, and nothing else runs.

> [!WARNING]
> OPPO doesn't support unlocking this phone. **It deletes everything on it, and can break it for good.**
> The unlock steps are put together from tools that work on phones with the same chip (OPPO A94 and Reno5 Lite, Helio P95). **Nobody has confirmed them for the Reno4 F (CPH2209)**, and its sibling Reno4 Lite is reported as *not* working with its latest firmware.
>
> You can skip parts 2 to 5: do part 1, then [part 6](#6-set-it-up) with `-Stock`. That gives most of the result, without any of the risk.

**What saves power?** Mostly parts 6 and 7: no mobile network, no Google or OPPO services, and AniZero letting the phone sleep. The unlock adds a clean system, and root.

Every part ends with a check. If it fails, stop there and don't go on with the next one.

## 1. Prepare

1. Copy everything you want to keep off the phone.
2. Sign out of the Google and OPPO accounts, and turn off *Find my phone*. Otherwise the phone can lock you out after it's wiped.
3. Tap *Settings > About phone > Version > Build number* seven times. In the developer options, turn on **USB debugging**, **OEM unlocking**, and **Disable permission monitoring** if it's there.
4. Install Google's [platform-tools](https://developer.android.com/tools/releases/platform-tools) on the PC, open PowerShell in that folder, and write down what this shows:

   ```powershell
   .\adb shell getprop ro.product.model          # has to be CPH2209
   .\adb shell getprop ro.build.version.release  # Android version
   .\adb shell getprop ro.build.display.id       # exact firmware
   .\adb shell getprop ro.boot.slot_suffix       # empty, _a or _b
   ```
5. On Android 10, update to Android 11 first, the tool of part 4 doesn't work with 10. **Don't install any other update**, newer firmware can block the unlock.

**Check:** the model is CPH2209, Android is 11 or newer, *OEM unlocking* could be turned on, the battery is above 60%.

## 2. Back up everything

This only reads. Nothing on the phone changes yet.

1. Install [Python](https://www.python.org/downloads/) (3.10 to 3.13), [Git](https://git-scm.com/download/win), and [UsbDk](https://github.com/daynix/UsbDk/releases). Then follow [mtkclient's instructions for Windows](https://github.com/bkerler/mtkclient/blob/main/README-WINDOWS.md). Don't use paid "unlock tools" or `.exe` files from forums, many steal data.
2. Turn the phone off. Start the first command, hold **both volume buttons**, and connect the cable. Release them when the tool finds the phone. If it isn't found, try only volume up or volume down.

   ```powershell
   python mtk.py printgpt
   python mtk.py r preloader preloader_boot1.bin --parttype boot1
   python mtk.py r preloader preloader_boot2.bin --parttype boot2
   python mtk.py rl backup --skip userdata
   ```
3. Copy both preloader files and the `backup` folder to a second place. `nvram`, `nvdata`, `persist` and `proinfo` only exist for your phone. The Wi-Fi may never work again without them.
4. Download the stock firmware for **exactly** your build and region, as another way back.

**Check:** the tool said `All Dumped partitions success`, and none of the files are empty. If you see DAA or SLA errors, this firmware blocks the tool. Stop, and use `-Stock` in part 6.

## 3. Unlock

This deletes everything on the phone.

```powershell
python mtk.py e metadata,userdata,md_udc
python mtk.py da seccfg unlock
python mtk.py reset
```

Disconnect the cable. A warning about the unlocked phone at every start is normal. If it mentions *dm-verity*, press the power button once.

**Check:** the phone starts and shows the setup. If it doesn't, go back with:

```powershell
python mtk.py w seccfg backup\seccfg.bin
python mtk.py e metadata,userdata,md_udc
python mtk.py reset
```

## 4. Get into fastboot

Turn USB debugging on again, then run `.\adb reboot bootloader` and `.\fastboot devices`.

**If the phone is listed, go to part 5.** If it just restarts, OPPO has locked fastboot. [oppo-mtk-fastboot-unlock](https://github.com/Shocked-Cat/oppo-mtk-fastboot-unlock) changes the preloader to open it.

> [!CAUTION]
> This is the most dangerous step. The phone can't start without a working preloader.
> - Only use the preloader that you read from **this** phone in part 2. Never one from the internet.
> - Read the instructions of that project first. Patch `boot1`, or `boot2` if the slot in part 1 was `_b`.
> - Keep the battery above 60% and don't touch the cable.

**Check:** `.\fastboot devices` lists the phone, and `.\fastboot getvar unlocked` says `yes`. If it says `no`, run `.\fastboot flashing unlock` and confirm on the phone.

## 5. Install a clean system

There is no ROM for this phone, so this uses a *generic system image* (GSI). Wi-Fi, charging or sleep may not work with it, which is why it's tested before you rely on it.

1. Download LineageOS from [Andy Yan's builds](https://sourceforge.net/projects/andyyan-gsi/files): a **light** build (made for older phones), `arm64`, with a **v** in the name (`vN`, without Google and root). Unpack it, so it ends in `.img`.
2. Turn off the check that only allows OPPO's system. Turn the phone off and connect it like in part 2:

   ```powershell
   python mtk.py da vbmeta 3
   python mtk.py reset
   ```
3. Install it:

   ```powershell
   .\adb reboot bootloader
   .\fastboot reboot fastboot        # the screen changes to "fastbootd"
   .\fastboot getvar is-userspace    # has to say yes
   .\fastboot flash system lineage.img
   .\fastboot -w
   .\fastboot reboot
   ```

   If there isn't enough space, delete the `product` partition and flash again. It has only OPPO's extras, and is in your backup: `.\fastboot delete-logical-partition product` (`product_a` or `product_b` with slots).

**Check:** it starts within 10 minutes. Test the Wi-Fi, SD card and charging. Leave it for an hour with the screen off, the battery should drop by 1-2% at most.

**If it fails**, go back to OPPO's system:

```powershell
python mtk.py w super backup\super.bin
python mtk.py w vbmeta backup\vbmeta.bin     # vbmeta_a and vbmeta_a.bin with slots
python mtk.py e metadata,userdata,md_udc
python mtk.py reset
```

> [!CAUTION]
> **Never lock the bootloader again** while anything but OPPO's own system is installed. The phone won't start anymore.

## 6. Set it up

1. Get the `arm64-v8a` APK of AniZero 1.6.0 or newer, and the one of ZeroTorrent. Put them next to `setup.ps1`.
2. Turn on USB debugging, then look at what the script would do:

   ```powershell
   Set-ExecutionPolicy -Scope Process Bypass
   .\setup.ps1 -Apk AniZero.apk,ZeroTorrent.apk -DryRun
   ```
3. Run it again without `-DryRun`. Add `-Stock` if the phone still has OPPO's system. If `adb` isn't found, add `-Adb C:\path\to\adb.exe`.

It asks before it changes anything, and writes down what it removed. `.\setup.ps1 -Undo` brings the system apps back.

| Problem | Reason |
| ------- | ------ |
| Settings fail with `SecurityException` | *Disable permission monitoring* is off in the developer options |
| Installing fails with `UPDATE_INCOMPATIBLE` | The app is installed with another signing key. Back it up, uninstall it, and try again |
| An app can't be removed | OPPO protects some of them. Disable it in the settings of the phone |

## 7. Finish on the phone

1. Take the SIM card out, and set the **screen lock to *None***. After a restart, apps can't start before the phone is unlocked.
2. **ZeroTorrent**, in its *Behavior* settings: turn on *Auto-start*, *Keep running*, *Keep device awake* and *Close after finishing all downloads*. The phone then only stays awake while something is downloading. It has to be opened again for the next download.
3. **AniZero > Streaming**: add ZeroTorrent's download folder under *Folders*. Under *Dedicated device*, turn on *Always share* and *Use as home screen*. ZeroTorrent and Android's settings are now under *Open another app*.
4. **OPPO's system only:** allow *Auto-launch* and background activity for both apps in the battery settings.
5. In your router, give the phone a fixed IP address, so other devices still find it while it sleeps.
6. Add the vault on your other devices in their Streaming tab, with the PIN. Do this within 5 minutes of opening it on the vault, as it stops announcing itself when it sleeps. *Enter address* always works.

**Don't forward its port to the internet.** It has a 4-digit PIN and no encryption, that's only fine at home. Use a VPN like the one of your router to watch from outside.

**Check:** restart the phone and don't touch it. After two minutes, another device can play an episode. Wait an hour, and try it again. If that fails, turn on *Stay awake* below *Always share*.

## The battery

A phone that's always full and plugged in wears out its battery, which can swell. Look at it every few weeks. If the back lifts, stop using it. Don't cover it, and keep it away from anything that burns.

- **Simple:** a timer or smart plug that charges it for an hour or two per day.
- **With root:** install [Magisk](https://github.com/topjohnwu/Magisk) with the `boot` partition of your backup, then [ACC](https://github.com/VR-25/acc) to stay between about 40 and 60%. It depends on the phone whether ACC can stop the charging, so watch if it does.
