# what a command may do inside, one by one
"/c/Windows/Microsoft.NET/Framework64/v4.0.30319/csc.exe" -nologo -platform:x64 -out:room.exe "pc\\room.cs"; mkdir -p rr; D=$(cygpath -w "$PWD/rr")
go() { ./room.exe "$D" 20 o.txt "$(printf '%s' "$1" | base64 -w0)"; echo "== $1 -> $?"; cat o.txt; }
go 'echo a'
go 'echo a>nul'
go 'echo b>w.txt'
go 'type w.txt'
go 'del w.txt'
go 'if exist w.txt echo still'
go 'echo c>v.txt & del /f /q v.txt & dir /b'
go 'erase "%CD%\w.txt"'
go 'ren w.txt z.txt & dir /b'
go 'mkdir q & rmdir q & dir /b'
go 'powershell -NoProfile -Command "Remove-Item z.txt; Get-ChildItem -Name"'
go 'icacls . & icacls z.txt & icacls w.txt'
go 'whoami /groups'
go 'set'
go 'dir C:\'
icacls rr; icacls rr/*
