# How it works

## The modem (Anydata W140)

| USB ID | Mode | Interfaces |
|---|---|---|
| `05c6:98ff` | after plug-in | one mass-storage interface (disk and CD-ROM) |
| `05c6:6001` | after switching | 0: vendor serial; 1: AT (out `02`, in `83`); 2: AT (out `03`, in `84`); 3: QMI + data (int `85`, in `86`, out `04`); 4: disk |

- Switch: vendor control request `0x40`, request `0x0B`, value 1, index 0, no data ("SierraMode" in USB_ModeSwitch). The call
  itself returns an error because the modem re-enumerates at once.
- QMI goes over CDC encapsulated commands on interface 3 (DTR must be set). There is no WDA service. Data frames are 802.3.
- Some incoming packets arrive without the Ethernet header. The bridge adds it.
- The modem starts in disk mode again after every power loss.

## The app

1. Android starts `AttachActivity` through the `USB_DEVICE_ATTACHED` filter. It starts `ModemService` and closes.
2. The service runs the root side: `su` -> `tapexec` -> `app_process` with `com.usbmodem.Root`. Closing stdin stops it cleanly.
3. `tapexec` creates the TAP interface `wwan0` on file descriptor 9 and starts the Java part.
4. `Root` switches the modem, waits for the SIM and the network (AT), opens a QMI data session, sets the address on `wwan0`
   and copies frames between USB and the TAP.
5. `Root` registers `wwan0` with ConnectivityService through its own `NetworkAgent`, without `NOT_METERED`.

## Things that cost us time

- An interface called `eth0` or `usb0` also works, because the Ethernet service picks it up and runs DHCP. But that network is
  always unmetered, and `EthernetManager.updateConfiguration` allows changes only on automotive devices. Hence the name
  `wwan0` and the own `NetworkAgent`.
- Reading with `USBDEVFS_BULK` and no timeout waits uninterruptibly in the kernel. The process cannot exit and the interface
  stays. Asynchronous URBs (`UsbRequest`) do not have this problem.
- `UsbDevice` refuses to unparcel in a process that looks like the system server (`ActivityThread.systemMain()`), so the root
  side clears `mSystemThread` before it asks `UsbManager` for devices.
- The kernel has strict CFI, LTO and MODVERSIONS, which makes extra kernel modules hard. That is why everything is in user space.
