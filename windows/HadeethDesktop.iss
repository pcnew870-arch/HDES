#define AppName "حديث"
#define AppVersion "1.0.0"
#define AppExeName "HadeethDesktop.exe"

[Setup]
AppId={{82F4E9B1-6341-4ED4-BBA3-838F0CF1D29E}
AppName={#AppName}
AppVersion={#AppVersion}
DefaultDirName={autopf}\Hadeeth
DefaultGroupName={#AppName}
OutputDir=output
OutputBaseFilename=Hadeeth-Setup
ArchitecturesInstallIn64BitMode=x64
PrivilegesRequired=lowest
WizardStyle=modern
UninstallDisplayIcon={app}\{#AppExeName}

[Files]
Source: "bin\Release\net8.0-windows\win-x64\publish\{#AppExeName}"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\{#AppExeName}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExeName}"

[Run]
Filename: "{app}\{#AppExeName}"; Description: "تشغيل حديث"; Flags: postinstall nowait skipifsilent
