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

[Code]
// The UI runs in Microsoft Edge WebView2 (built into Windows 11 and updated Windows 10). Warn if it is missing.
function WebView2Installed(): Boolean;
var v: String;
begin
  Result := RegQueryStringValue(HKLM, 'SOFTWARE\WOW6432Node\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}', 'pv', v) or
            RegQueryStringValue(HKCU, 'Software\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}', 'pv', v);
  Result := Result and (v <> '') and (v <> '0.0.0.0');
end;

function InitializeSetup(): Boolean;
var code: Integer;
begin
  Result := True;
  if not WebView2Installed() then
    if MsgBox('VidSaver needs the Microsoft Edge WebView2 Runtime, which is not installed on this PC.' + #13#10 +
              'Open the Microsoft download page now? (Install it, then run VidSaver.)', mbConfirmation, MB_YESNO) = IDYES then
      ShellExec('open', 'https://go.microsoft.com/fwlink/p/?LinkId=2124703', '', '', SW_SHOW, ewNoWait, code);
end;

[Run]
Filename: "{app}\VidSaver.exe"; Description: "Launch VidSaver"; Flags: nowait postinstall skipifsilent
