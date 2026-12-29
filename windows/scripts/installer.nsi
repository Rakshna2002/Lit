Unicode true
Name "Lit"
OutFile "..\release\Lit-Setup-x64.exe"
InstallDir "$LOCALAPPDATA\Programs\Lit"
RequestExecutionLevel user
CRCCheck force
Icon "..\assets\Lit.ico"
UninstallIcon "..\assets\Lit.ico"
ShowInstDetails show
ShowUninstDetails show

Page instfiles
UninstPage uninstConfirm
UninstPage instfiles

Section "Lit" Main
  StrCpy $INSTDIR "$LOCALAPPDATA\Programs\Lit"
  SetOutPath "$INSTDIR"
  File /r "..\release\Lit-Portable\*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateDirectory "$SMPROGRAMS\Lit"
  CreateShortCut "$SMPROGRAMS\Lit\Lit.lnk" "$INSTDIR\pythonw.exe" '"$INSTDIR\main.py"' "$INSTDIR\assets\Lit.ico" 0 SW_SHOWNORMAL "" "Launch Lit"
  CreateShortCut "$SMPROGRAMS\Lit\Uninstall Lit.lnk" "$INSTDIR\Uninstall.exe"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Lit" "DisplayName" "Lit"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Lit" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Lit" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Lit" "Publisher" "Lit"
SectionEnd

Section "Uninstall"
  StrCmp $INSTDIR "$LOCALAPPDATA\Programs\Lit" +2
  Abort "Unexpected installation location; uninstall cancelled."
  Delete "$SMPROGRAMS\Lit\Lit.lnk"
  Delete "$SMPROGRAMS\Lit\Uninstall Lit.lnk"
  RMDir "$SMPROGRAMS\Lit"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Lit"
  RMDir /r "$INSTDIR"
SectionEnd
