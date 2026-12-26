# AssetVault — Home, Car & Card Vault (Zero-Knowledge E2EE)

Personal Android app (Jetpack Compose • Clean Samsung One UI Expressive) paired with a private **Cloudflare Workers + D1** Zero-Knowledge End-to-End Encrypted sync backend.

## Highlights
- **Home & Car Logbook:** Hierarchical Home → Appliances, Vehicles, Specs Vault (Thai templates), Dual-Trigger (Date + Mileage) maintenance predictor, Service & Fuel/EV (`L` & `kWh`) consumption charts, private Document Vault, and A4 PDF History Export.
- **Card & ID Vault:** Front & Back capture, offline ML Kit OCR + Passport MRZ parser, Biometric reveal, `FLAG_SECURE`, expiry alerts (including 180-day passport rule), and **Watermarked A4 Copy PDF Generator** (`สำเนาถูกต้อง` + diagonal strike-through lines).
- **Hybrid AI Photo Triage:** Snap or share any photo (cards, fuel/EV receipts, repair bills, appliance nameplates, technician business cards) to classify & extract fields automatically (100% On-Device offline by default + optional Gemini Vision AI boost).
- **Android System Integration:** Share Sheet receiver (`image/*`, `application/pdf`, `text/plain`), Calendar/Contacts/Spec-Share export, App Shortcuts, Android `AutofillService`, and Samsung Quick Settings Tile (`AssetVault คัดลอกด่วน`).
- **Zero-Knowledge E2EE Sync:** PBKDF2-HMAC-SHA256 (120,000 iterations) + AES-256-GCM client-side encryption synced to Cloudflare D1.
- **Direct GitHub In-App OTA Updates:** Check, download, and install new APK releases directly inside the app.

## Publishing a New Update (1-Command Release)
Whenever you update the code and want your phone to pull the update directly inside the app:

```bash
./scripts/release.sh 1.4.1 "ปรับปรุงฟีเจอร์ใหม่..."
```

This script automatically updates `versionCode`/`versionName`, runs all unit tests, builds the `arm64-v8a` APK with the same signing key, commits & pushes to GitHub, and creates a GitHub Release with the APK attached!
