Copy libserial_port.so here for RFID serial port on Android 5.1+ (e.g. DEJIE DJ-A02-A).

The app uses package android_serialport_api and expects:
- open(String path, int baudrate, int flags) -> FileDescriptor
- close() (instance method, reads mFd from SerialPort)

You can extract the .so from AnimalRead.apk (lib/armeabi-v7a/libserial_port.so)
or use the one from android-serialport-api (cepr) built for this ABI.

Without this file, the app will show "Serial failed" but broadcast scanning
and the Scan button will still work if the device sends scan broadcasts.
