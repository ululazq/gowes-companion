"""Band tiruan yang menyiarkan detak jantung ke emulator lewat radio Bluetooth virtual. bpm dibaca dari berkas/bpm."""
import asyncio, struct
from bumble.core import AdvertisingData, UUID
from bumble.device import Device
from bumble.gatt import Characteristic, CharacteristicValue, Service
from bumble.hci import Address
from bumble.transport import open_transport

HR = UUID.from_16_bits(0x180D)

def bpm(): return int(open("berkas/bpm").read())

async def main():
    async with await open_transport("android-netsim") as hci:
        device = Device.with_hci("HUAWEI Band Uji", Address("F0:F1:F2:F3:F4:F5"), hci.source, hci.sink)
        angka = Characteristic(UUID.from_16_bits(0x2A37), Characteristic.Properties.NOTIFY, Characteristic.READABLE, CharacteristicValue(read=lambda _: struct.pack("BB", 6, bpm())))
        device.add_services([Service(HR, [angka])])
        device.advertising_data = bytes(AdvertisingData([(AdvertisingData.FLAGS, bytes([6])), (AdvertisingData.COMPLETE_LOCAL_NAME, b"HUAWEI Band Uji"), (AdvertisingData.COMPLETE_LIST_OF_16_BIT_SERVICE_CLASS_UUIDS, bytes(HR))]))
        device.on("connection", lambda c: print("tersambung", c, flush=True))
        await device.power_on(); await device.start_advertising(auto_restart=True); print("menyiarkan", flush=True)
        while True:
            await asyncio.sleep(1)
            if bpm() > 0: await device.notify_subscribers(angka)

asyncio.run(main())
