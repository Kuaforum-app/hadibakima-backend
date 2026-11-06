$kok = 'D:\berber-randevu-sistemi-BACKEND\tools\orkestra'
$a = @('orkestra.mjs','calistir')
if ($env:ORKESTRA_ID) { $a += $env:ORKESTRA_ID }
Start-Process -FilePath 'node.exe' -ArgumentList $a -WorkingDirectory $kok `
  -RedirectStandardOutput "$kok\calistir-out.log" -RedirectStandardError "$kok\calistir-err.log" -WindowStyle Hidden
