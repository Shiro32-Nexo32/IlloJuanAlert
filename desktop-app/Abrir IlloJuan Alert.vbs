Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = "c:\Users\usuario\AndroidStudioProjects\IlloJuanAlert2\desktop-app"
WshShell.Run """c:\Users\usuario\AndroidStudioProjects\IlloJuanAlert2\desktop-app\node_modules\electron\dist\electron.exe"" .", 0, False
