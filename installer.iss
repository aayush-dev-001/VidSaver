; Inno Setup script: builds VidSaver-Setup.exe from dist\VidSaver (run on Windows: iscc installer.iss)
#define AppVersion GetEnv("APP_VERSION")
#if AppVersion == ""
  #define AppVersion "1.0.0"
#endif
[Setup]
AppId={{6C1C6E7E-1F0B-4B3E-9C1A-5A1D0F7B2E11}
AppName=VidSaver
AppVersion={#AppVersion}
AppPublisher=VidSaver
DefaultDirName={autopf}\VidSaver
DefaultGroupName=VidSaver
OutputDir=dist
OutputBaseFilename=VidSaver-Setup-{#AppVersion}
SetupIconFile=assets\icon.ico
UninstallDisplayIcon={app}\VidSaver.exe
Compression=lzma2
SolidCompression=yes
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequiredOverridesAllowed=dialog
WizardStyle=modern

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; GroupDescription: "Shortcuts:"

[Files]
Source: "dist\VidSaver\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion

[Icons]
Name: "{group}\VidSaver"; Filename: "{app}\VidSaver.exe"
Name: "{group}\Uninstall VidSaver"; Filename: "{uninstallexe}"
Name: "{autodesktop}\VidSaver"; Filename: "{app}\VidSaver.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\VidSaver.exe"; Description: "Launch VidSaver"; Flags: nowait postinstall skipifsilent
