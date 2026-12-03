import { spawnSync } from "node:child_process";

const adb = process.env.ADB || "/tmp/android-sdk/platform-tools/adb";
const listed = spawnSync(adb, ["devices"], { encoding: "utf8" });
const phones = (listed.stdout || "")
  .split("\n")
  .map((line) => line.trim())
  .filter((line) => line.endsWith("\tdevice"));

if (phones.length === 0) {
  console.log("Appium nu poate porni: niciun telefon sau emulator nu este conectat.");
  process.exit(2);
}

console.log("Telefon găsit:", phones.join(", "));
console.log("Pașii Appium: instalează Halovyn-1.8.6.apk, deschide ecranul, verifică Meniu, Acțiuni, Pauză.");
