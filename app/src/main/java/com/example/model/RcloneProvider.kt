package com.example.model

import androidx.compose.ui.graphics.Color

enum class ProviderCategory(val label: String) {
    CLOUD_DRIVE("Cloud Drives"),
    OBJECT_STORAGE("Object Storage"),
    NETWORK_NAS("Network & NAS"),
    VIRTUAL_OVERLAY("Overlay & Local")
}

enum class ProviderAuthType(val badgeLabel: String) {
    OAUTH2("OAuth2"),
    CREDENTIALS("Account"),
    ENDPOINT_KEYS("API Keys"),
    OVERLAY("Overlay"),
    LOCAL_PATH("Path")
}

data class ProviderConfigField(
    val key: String,
    val label: String,
    val hint: String = "",
    val isSecret: Boolean = false,
    val isRequired: Boolean = true,
    val defaultValue: String = "",
    val isNumeric: Boolean = false
)

data class RcloneProvider(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val category: ProviderCategory,
    val authType: ProviderAuthType,
    val accentColor: Color,
    val fields: List<ProviderConfigField> = emptyList(),
    val supportsAbout: Boolean = true,
    val oauthNote: String = ""
)

object RcloneProviderCatalog {

    val allProviders: List<RcloneProvider> = listOf(
        // --- CLOUD DRIVES ---
        RcloneProvider(
            id = "drive",
            displayName = "Google Drive",
            subtitle = "Full top-level My Drive & Shared Drives",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF1A73E8),
            fields = listOf(
                ProviderConfigField("root_folder_id", "Root Folder ID (Optional)", "Leave blank for full top-level Drive", isRequired = false),
                ProviderConfigField("client_id", "OAuth Client ID (Rclone Fallback)", "Optional custom client ID", isRequired = false),
                ProviderConfigField("client_secret", "OAuth Client Secret (Rclone Fallback)", "Optional custom secret", isSecret = true, isRequired = false)
            ),
            oauthNote = "Sign in once with your Google account for full top-level Google Drive access via the Drive API."
        ),
        RcloneProvider(
            id = "dropbox",
            displayName = "Dropbox",
            subtitle = "Dropbox personal & team spaces",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF0061FF),
            fields = listOf(
                ProviderConfigField("client_id", "App Key (Optional)", "Leave blank for rclone default", isRequired = false),
                ProviderConfigField("client_secret", "App Secret (Optional)", "Optional custom secret", isSecret = true, isRequired = false)
            ),
            oauthNote = "Sign in with Dropbox OAuth2 to mount your cloud volume."
        ),
        RcloneProvider(
            id = "onedrive",
            displayName = "Microsoft OneDrive",
            subtitle = "Personal, Business & SharePoint",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF0078D4),
            fields = listOf(
                ProviderConfigField("drive_type", "Drive Type", "personal / business / documentLibrary", defaultValue = "personal", isRequired = false),
                ProviderConfigField("client_id", "Client ID (Optional)", "Azure App ID", isRequired = false)
            ),
            oauthNote = "Supports multiple Microsoft personal and work accounts."
        ),
        RcloneProvider(
            id = "box",
            displayName = "Box",
            subtitle = "Box cloud content management",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF0061D5),
            fields = listOf(
                ProviderConfigField("box_sub_type", "Account Type", "user / enterprise", defaultValue = "user", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "pcloud",
            displayName = "pCloud",
            subtitle = "Encrypted EU/US cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF00B4D8),
            fields = listOf(
                ProviderConfigField("hostname", "API Hostname", "api.pcloud.com or eapi.pcloud.com", defaultValue = "api.pcloud.com", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "mega",
            displayName = "MEGA",
            subtitle = "End-to-end encrypted cloud drive",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFFD9272E),
            fields = listOf(
                ProviderConfigField("user", "Email Address", "user@example.com"),
                ProviderConfigField("pass", "Password", "Account password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "protondrive",
            displayName = "Proton Drive",
            subtitle = "Zero-knowledge encrypted drive",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF6D4AFF),
            fields = listOf(
                ProviderConfigField("username", "Proton Username / Email", "user@proton.me"),
                ProviderConfigField("password", "Password", "Account password", isSecret = true),
                ProviderConfigField("2fa", "2FA Code (If Enabled)", "6-digit authenticator code", isRequired = false, isNumeric = true)
            )
        ),
        RcloneProvider(
            id = "iclouddrive",
            displayName = "iCloud Drive",
            subtitle = "Apple iCloud Drive storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF3385FF),
            fields = listOf(
                ProviderConfigField("apple_id", "Apple ID", "user@icloud.com"),
                ProviderConfigField("password", "Password", "Apple ID password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "google photos",
            displayName = "Google Photos",
            subtitle = "Albums & photo library access",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF4285F4),
            supportsAbout = false,
            fields = listOf(
                ProviderConfigField("read_only", "Read Only", "true or false", defaultValue = "false", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "koofr",
            displayName = "Koofr",
            subtitle = "European privacy-first cloud",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF009688),
            fields = listOf(
                ProviderConfigField("provider", "Service", "koofr / digiboxx / other", defaultValue = "koofr"),
                ProviderConfigField("user", "Email", "Account email"),
                ProviderConfigField("password", "App Password", "Generated app password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "yandex",
            displayName = "Yandex Disk",
            subtitle = "Yandex cloud drive",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFFFFCC00)
        ),
        RcloneProvider(
            id = "jottacloud",
            displayName = "Jottacloud",
            subtitle = "Norwegian cloud backup & sync",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF2B6CB0)
        ),
        RcloneProvider(
            id = "seafile",
            displayName = "Seafile",
            subtitle = "Self-hosted encrypted file sync",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFFFF8800),
            fields = listOf(
                ProviderConfigField("url", "Server URL", "https://cloud.example.com"),
                ProviderConfigField("user", "Email / Username", "user@example.com"),
                ProviderConfigField("pass", "Password", "Account password", isSecret = true),
                ProviderConfigField("library", "Library Name (Optional)", "Leave blank for all libraries", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "hidrive",
            displayName = "IONOS HiDrive",
            subtitle = "HiDrive cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF003D8F)
        ),
        RcloneProvider(
            id = "opendrive",
            displayName = "OpenDrive",
            subtitle = "OpenDrive cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF2B7CE9),
            fields = listOf(
                ProviderConfigField("username", "Username", "Account username"),
                ProviderConfigField("password", "Password", "Account password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "mailru",
            displayName = "Mail.ru Cloud",
            subtitle = "Mail.ru cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF005FF9),
            fields = listOf(
                ProviderConfigField("user", "Email", "user@mail.ru"),
                ProviderConfigField("pass", "App Password", "External app password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "zoho",
            displayName = "Zoho WorkDrive",
            subtitle = "Zoho team & personal folders",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF1976D2),
            fields = listOf(
                ProviderConfigField("region", "Data Center Region", "com / eu / in / com.au / jp", defaultValue = "com", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "sugarsync",
            displayName = "SugarSync",
            subtitle = "SugarSync cloud sync",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF39B54A),
            fields = listOf(
                ProviderConfigField("app_id", "App ID", "SugarSync App ID"),
                ProviderConfigField("access_key_id", "Access Key ID", "Public access key"),
                ProviderConfigField("private_access_key", "Private Access Key", "Private key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "sharefile",
            displayName = "Citrix ShareFile",
            subtitle = "Enterprise content collaboration",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF0096D6)
        ),
        RcloneProvider(
            id = "filefabric",
            displayName = "Enterprise File Fabric",
            subtitle = "Storage Made Easy File Fabric",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF1E88E5),
            fields = listOf(
                ProviderConfigField("url", "Fabric URL", "https://eu.storagemadeeasy.com"),
                ProviderConfigField("token", "API Token", "Permanent API token", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "putio",
            displayName = "Put.io",
            subtitle = "Cloud media & file storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFFF5C518)
        ),
        RcloneProvider(
            id = "pikpak",
            displayName = "PikPak",
            subtitle = "Private cloud drive",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF3D7EFF),
            fields = listOf(
                ProviderConfigField("username", "Username / Email", "Account email"),
                ProviderConfigField("password", "Password", "Account password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "pixeldrain",
            displayName = "Pixeldrain",
            subtitle = "File sharing & cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF546E7A),
            fields = listOf(
                ProviderConfigField("api_key", "API Key", "Pixeldrain API key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "fichier",
            displayName = "1Fichier",
            subtitle = "1Fichier cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFFEF6C00),
            fields = listOf(
                ProviderConfigField("api_key", "API Key", "1Fichier API key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "premiumizeme",
            displayName = "Premiumize.me",
            subtitle = "Cloud downloader & storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF00ACC1)
        ),
        RcloneProvider(
            id = "quatrix",
            displayName = "Quatrix",
            subtitle = "Maytech Quatrix MFT",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF1565C0),
            fields = listOf(
                ProviderConfigField("host", "Host", "company.quatrix.it"),
                ProviderConfigField("api_key", "API Key", "Quatrix API key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "gofile",
            displayName = "Gofile",
            subtitle = "Gofile cloud storage",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF0288D1),
            fields = listOf(
                ProviderConfigField("access_token", "Access Token", "Account API token", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "linkbox",
            displayName = "Linkbox",
            subtitle = "Linkbox cloud drive",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF00897B),
            fields = listOf(
                ProviderConfigField("token", "Token", "Linkbox token", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "internetarchive",
            displayName = "Internet Archive",
            subtitle = "Archive.org S3-like buckets",
            category = ProviderCategory.CLOUD_DRIVE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF37474F),
            fields = listOf(
                ProviderConfigField("access_key_id", "Access Key", "IA S3 access key"),
                ProviderConfigField("secret_access_key", "Secret Key", "IA S3 secret key", isSecret = true)
            )
        ),

        // --- OBJECT STORAGE ---
        RcloneProvider(
            id = "s3",
            displayName = "Amazon S3 & Compatible",
            subtitle = "AWS S3, Cloudflare R2, MinIO, Wasabi, Spaces",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFFFF9900),
            fields = listOf(
                ProviderConfigField("provider", "S3 Provider", "AWS / Cloudflare / Minio / Wasabi / DigitalOcean", defaultValue = "AWS"),
                ProviderConfigField("access_key_id", "Access Key ID", "AKIA..."),
                ProviderConfigField("secret_access_key", "Secret Access Key", "Secret key", isSecret = true),
                ProviderConfigField("region", "Region", "us-east-1 / auto", defaultValue = "us-east-1", isRequired = false),
                ProviderConfigField("endpoint", "Endpoint URL (Non-AWS)", "https://s3.example.com", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "google cloud storage",
            displayName = "Google Cloud Storage",
            subtitle = "GCS buckets & enterprise archive",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.OAUTH2,
            accentColor = Color(0xFF4285F4),
            fields = listOf(
                ProviderConfigField("project_number", "GCP Project Number", "Optional for listing buckets", isRequired = false, isNumeric = true),
                ProviderConfigField("location", "Bucket Location", "us / eu / asia", defaultValue = "us", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "b2",
            displayName = "Backblaze B2",
            subtitle = "Low-cost B2 cloud object storage",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFFE21E26),
            fields = listOf(
                ProviderConfigField("account", "Account / Key ID", "Application Key ID"),
                ProviderConfigField("key", "Application Key", "Secret application key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "azureblob",
            displayName = "Azure Blob Storage",
            subtitle = "Microsoft Azure object containers",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF0089D6),
            fields = listOf(
                ProviderConfigField("account", "Storage Account Name", "mystorageaccount"),
                ProviderConfigField("key", "Account Key / SAS", "Shared access key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "azurefiles",
            displayName = "Azure Files",
            subtitle = "Managed Azure file shares",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF0078D4),
            fields = listOf(
                ProviderConfigField("account", "Storage Account Name", "mystorageaccount"),
                ProviderConfigField("share_name", "File Share Name", "myshare"),
                ProviderConfigField("key", "Account Key", "Shared key", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "oracleobjectstorage",
            displayName = "Oracle Object Storage",
            subtitle = "OCI Object Storage buckets",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFFF80000),
            fields = listOf(
                ProviderConfigField("namespace", "OCI Namespace", "Tenancy namespace"),
                ProviderConfigField("compartment", "Compartment OCID", "ocid1.compartment..."),
                ProviderConfigField("region", "Region", "us-ashburn-1"),
                ProviderConfigField("config_file", "Auth Token / Key", "API key or token", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "oss",
            displayName = "Alibaba Cloud OSS",
            subtitle = "Aliyun Object Storage Service",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFFFF6A00),
            fields = listOf(
                ProviderConfigField("access_key_id", "Access Key ID", "LTAI..."),
                ProviderConfigField("secret_access_key", "Access Key Secret", "Secret key", isSecret = true),
                ProviderConfigField("endpoint", "Endpoint", "oss-us-west-1.aliyuncs.com")
            )
        ),
        RcloneProvider(
            id = "swift",
            displayName = "OpenStack Swift",
            subtitle = "Swift object & container storage",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFFED1944),
            fields = listOf(
                ProviderConfigField("auth", "Auth URL", "https://auth.example.com/v3"),
                ProviderConfigField("user", "Username", "swift-user"),
                ProviderConfigField("key", "API Key / Password", "Password or key", isSecret = true),
                ProviderConfigField("tenant", "Tenant / Project", "Project name", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "storj",
            displayName = "Storj DCS",
            subtitle = "Decentralized encrypted object cloud",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF2683FF),
            fields = listOf(
                ProviderConfigField("access_grant", "Access Grant", "Serialized Storj access grant", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "sia",
            displayName = "Sia Decentralized",
            subtitle = "Sia renterd API storage",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF1ED660),
            fields = listOf(
                ProviderConfigField("api_url", "API URL", "http://127.0.0.1:9980"),
                ProviderConfigField("api_password", "API Password", "renterd password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "qingstor",
            displayName = "QingStor",
            subtitle = "QingCloud object storage",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF00AA71),
            fields = listOf(
                ProviderConfigField("access_key_id", "Access Key ID", "Key ID"),
                ProviderConfigField("secret_access_key", "Secret Access Key", "Secret", isSecret = true),
                ProviderConfigField("zone", "Zone", "pek3a", defaultValue = "pek3a")
            )
        ),
        RcloneProvider(
            id = "netstorage",
            displayName = "Akamai NetStorage",
            subtitle = "Akamai CDN NetStorage HTTP API",
            category = ProviderCategory.OBJECT_STORAGE,
            authType = ProviderAuthType.ENDPOINT_KEYS,
            accentColor = Color(0xFF009BDE),
            fields = listOf(
                ProviderConfigField("host", "Host", "example-nsu.akamaihd.net"),
                ProviderConfigField("account", "Account", "Upload account"),
                ProviderConfigField("secret", "Secret Key", "HTTP API key", isSecret = true)
            )
        ),

        // --- NETWORK & NAS ---
        RcloneProvider(
            id = "webdav",
            displayName = "WebDAV / Nextcloud",
            subtitle = "Nextcloud, ownCloud & WebDAV servers",
            category = ProviderCategory.NETWORK_NAS,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF0082C9),
            fields = listOf(
                ProviderConfigField("url", "WebDAV URL", "https://cloud.example.com/remote.php/dav/files/user/"),
                ProviderConfigField("vendor", "Server Type", "nextcloud / owncloud / sharepoint / other", defaultValue = "nextcloud", isRequired = false),
                ProviderConfigField("user", "Username", "Username"),
                ProviderConfigField("pass", "Password / App Token", "Password", isSecret = true)
            )
        ),
        RcloneProvider(
            id = "sftp",
            displayName = "SFTP (SSH)",
            subtitle = "Secure SSH File Transfer Protocol",
            category = ProviderCategory.NETWORK_NAS,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF2E7D32),
            fields = listOf(
                ProviderConfigField("host", "Host / IP", "nas.local or 192.168.1.10"),
                ProviderConfigField("port", "SSH Port", "22", defaultValue = "22", isNumeric = true),
                ProviderConfigField("user", "SSH Username", "ubuntu"),
                ProviderConfigField("pass", "Password (or Blank for Key)", "Password", isSecret = true, isRequired = false),
                ProviderConfigField("key_pem", "Private Key PEM (Optional)", "-----BEGIN OPENSSH PRIVATE KEY-----", isSecret = true, isRequired = false)
            )
        ),
        RcloneProvider(
            id = "smb",
            displayName = "SMB / CIFS",
            subtitle = "Windows, macOS & NAS file shares",
            category = ProviderCategory.NETWORK_NAS,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF0078D7),
            fields = listOf(
                ProviderConfigField("host", "Server Host / IP", "192.168.1.50"),
                ProviderConfigField("port", "Port", "445", defaultValue = "445", isNumeric = true, isRequired = false),
                ProviderConfigField("user", "Username", "guest or username"),
                ProviderConfigField("pass", "Password", "Share password", isSecret = true, isRequired = false),
                ProviderConfigField("domain", "Workgroup / Domain", "WORKGROUP", defaultValue = "WORKGROUP", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "ftp",
            displayName = "FTP / FTPS",
            subtitle = "Standard & TLS-encrypted FTP",
            category = ProviderCategory.NETWORK_NAS,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFF5C6BC0),
            fields = listOf(
                ProviderConfigField("host", "FTP Host", "ftp.example.com"),
                ProviderConfigField("port", "Port", "21", defaultValue = "21", isNumeric = true),
                ProviderConfigField("user", "Username", "anonymous or user"),
                ProviderConfigField("pass", "Password", "FTP password", isSecret = true, isRequired = false),
                ProviderConfigField("explicit_tls", "Explicit FTPS (TLS)", "true or false", defaultValue = "true", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "http",
            displayName = "HTTP Directory",
            subtitle = "Read-only HTTP index listing",
            category = ProviderCategory.NETWORK_NAS,
            authType = ProviderAuthType.LOCAL_PATH,
            accentColor = Color(0xFF0277BD),
            supportsAbout = false,
            fields = listOf(
                ProviderConfigField("url", "Base HTTP URL", "https://files.example.com/")
            )
        ),
        RcloneProvider(
            id = "hdfs",
            displayName = "Hadoop HDFS",
            subtitle = "Apache Hadoop Distributed File System",
            category = ProviderCategory.NETWORK_NAS,
            authType = ProviderAuthType.CREDENTIALS,
            accentColor = Color(0xFFF9A825),
            fields = listOf(
                ProviderConfigField("namenode", "NameNode Address", "namenode:8020"),
                ProviderConfigField("username", "HDFS User", "hdfs")
            )
        ),

        // --- VIRTUAL / OVERLAY / LOCAL ---
        RcloneProvider(
            id = "crypt",
            displayName = "Crypt (Encrypted)",
            subtitle = "Zero-knowledge encryption over any remote",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF3949AB),
            fields = listOf(
                ProviderConfigField("remote", "Target Remote & Path", "my_drive:encrypted_vault"),
                ProviderConfigField("password", "Encryption Passphrase", "Strong passphrase", isSecret = true),
                ProviderConfigField("password2", "Salt Passphrase (Optional)", "Secondary salt", isSecret = true, isRequired = false),
                ProviderConfigField("filename_encryption", "Filename Encryption", "standard / obfuscate / off", defaultValue = "standard", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "union",
            displayName = "Union",
            subtitle = "Merge multiple remotes into one root",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF00838F),
            fields = listOf(
                ProviderConfigField("upstreams", "Upstream Remotes", "remote1:path remote2:path"),
                ProviderConfigField("action_policy", "Action Policy", "epall / all / ff", defaultValue = "epall", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "combine",
            displayName = "Combine",
            subtitle = "Group multiple remotes as subfolders",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF00695C),
            fields = listOf(
                ProviderConfigField("upstreams", "Named Upstreams", "work=drive1: personal=drive2:")
            )
        ),
        RcloneProvider(
            id = "alias",
            displayName = "Alias",
            subtitle = "Shortcut path inside another remote",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF1565C0),
            fields = listOf(
                ProviderConfigField("remote", "Target Remote Path", "drive1:/Documents/Projects")
            )
        ),
        RcloneProvider(
            id = "chunker",
            displayName = "Chunker",
            subtitle = "Split large files across any remote",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF455A64),
            fields = listOf(
                ProviderConfigField("remote", "Target Remote", "drive1:/chunked"),
                ProviderConfigField("chunk_size", "Chunk Size", "2G / 500M / 100M", defaultValue = "500M")
            )
        ),
        RcloneProvider(
            id = "compress",
            displayName = "Compress",
            subtitle = "Transparent gzip/zstd compression overlay",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF558B2F),
            fields = listOf(
                ProviderConfigField("remote", "Target Remote", "drive1:/compressed"),
                ProviderConfigField("mode", "Compression Mode", "gzip / zstd", defaultValue = "gzip", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "hasher",
            displayName = "Hasher",
            subtitle = "Cache & serve checksums for remotes",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.OVERLAY,
            accentColor = Color(0xFF6A1B9A),
            fields = listOf(
                ProviderConfigField("remote", "Target Remote", "drive1:")
            )
        ),
        RcloneProvider(
            id = "local",
            displayName = "App Private Vault",
            subtitle = "Local isolated workspace inside Rover",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.LOCAL_PATH,
            accentColor = Color(0xFF0B57D0),
            fields = listOf(
                ProviderConfigField("subpath", "Subfolder Name", "vault", defaultValue = "vault", isRequired = false)
            )
        ),
        RcloneProvider(
            id = "memory",
            displayName = "In-Memory Scratch",
            subtitle = "Ephemeral high-speed RAM volume",
            category = ProviderCategory.VIRTUAL_OVERLAY,
            authType = ProviderAuthType.LOCAL_PATH,
            accentColor = Color(0xFF78909C),
            supportsAbout = false
        )
    )

    // Rclone backend tiers from https://rclone.org/tiers/. Unlisted backends remain unrated.
    private val supportTiers = mapOf(
        "alias" to 1,
        "azureblob" to 1,
        "azurefiles" to 2,
        "b2" to 1,
        "box" to 1,
        "chunker" to 4,
        "combine" to 1,
        "compress" to 4,
        "crypt" to 1,
        "drive" to 1,
        "dropbox" to 1,
        "fichier" to 3,
        "filefabric" to 4,
        "ftp" to 1,
        "gofile" to 1,
        "google cloud storage" to 1,
        "google photos" to 5,
        "hasher" to 4,
        "hdfs" to 2,
        "hidrive" to 1,
        "http" to 3,
        "iclouddrive" to 4,
        "internetarchive" to 3,
        "jottacloud" to 2,
        "koofr" to 2,
        "linkbox" to 5,
        "local" to 1,
        "mailru" to 1,
        "mega" to 2,
        "memory" to 1,
        "netstorage" to 1,
        "onedrive" to 1,
        "opendrive" to 1,
        "oracleobjectstorage" to 1,
        "pcloud" to 1,
        "pikpak" to 1,
        "pixeldrain" to 1,
        "premiumizeme" to 3,
        "protondrive" to 4,
        "putio" to 2,
        "qingstor" to 3,
        "quatrix" to 3,
        "s3" to 1,
        "seafile" to 3,
        "sftp" to 1,
        "sharefile" to 5,
        "sia" to 4,
        "smb" to 2,
        "storj" to 1,
        "sugarsync" to 3,
        "swift" to 1,
        "union" to 1,
        "webdav" to 1,
        "yandex" to 1,
        "zoho" to 3
    )

    fun supportTierFor(providerId: String): Int? = supportTiers[providerId.lowercase()]

    fun findById(id: String): RcloneProvider? =
        allProviders.firstOrNull { it.id.equals(id, ignoreCase = true) }

    fun mergeDynamicProviders(discoveredIds: List<Pair<String, String>>): List<RcloneProvider> {
        val existingIds = allProviders.map { it.id.lowercase() }.toSet()
        val extras = discoveredIds
            .filter { (id, _) -> id.lowercase() !in existingIds }
            .map { (id, desc) ->
                RcloneProvider(
                    id = id,
                    displayName = id.replaceFirstChar { it.uppercase() },
                    subtitle = desc.ifBlank { "Rclone $id storage backend" },
                    category = ProviderCategory.CLOUD_DRIVE,
                    authType = ProviderAuthType.CREDENTIALS,
                    accentColor = Color(0xFF0B57D0),
                    fields = listOf(
                        ProviderConfigField("user", "Username / Key", "Optional", isRequired = false),
                        ProviderConfigField("pass", "Password / Secret", "Optional", isSecret = true, isRequired = false)
                    )
                )
            }
        return allProviders + extras
    }
}
