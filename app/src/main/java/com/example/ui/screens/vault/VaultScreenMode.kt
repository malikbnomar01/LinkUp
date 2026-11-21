package com.example.ui.screens.vault

enum class VaultScreenMode {
    ENTRY,       // Page 1: Vault entry / Premium lock
    AUTH,        // Page 2: Vault authentication (PIN, Biometric, Recovery)
    HOME,        // Page 3: Vault home (Categories, Folders, Search, Items, Decrypted Preview)
    IMPORT,      // Page 4: Import files (Browse, Select, Move vs Copy, Encryption Verification)
    SETTINGS,    // Page 5: Vault settings (PIN, Biometrics, Auto-lock, Audit Log, Storage stats)
    EXPIRED      // Page 6: Premium status / Expired access notice
}

enum class VaultSortBy {
    DATE_DESC,
    DATE_ASC,
    NAME_ASC,
    NAME_DESC,
    SIZE_DESC,
    SIZE_ASC
}
