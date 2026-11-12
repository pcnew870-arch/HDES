# نسخة Windows

التطبيق يفتح الموقع المنشور `https://omarprogarmmer.github.io/HDEES/` داخل نافذة Windows. يحتاج اتصال إنترنت وMicrosoft Edge WebView2 Runtime.

## تشغيل النسخة دون بناء EXE

شغّل `Run-Hadeeth.bat` لفتح الموقع في نافذة تطبيق Microsoft Edge. تحتاج هذه الطريقة إلى اتصال بالإنترنت، وتعرض الموقع المنشور عند كل تشغيل لتصل تحديثاته تلقائياً. وللتثبيت من Edge، افتح الموقع ثم اختر **Apps > Install this site as an app**.

## بناء الملف التنفيذي

من مجلد `windows` شغّل:

```powershell
dotnet publish .\HadeethDesktop.csproj -c Release
```

ينتج ملف Windows x64 مستقل عن تثبيت .NET في:

`bin\Release\net8.0-windows\win-x64\publish\HadeethDesktop.exe`

## إنشاء ملف التثبيت

ثبّت Inno Setup ثم افتح `HadeethDesktop.iss` واضغط Compile. ملف التثبيت الناتج يظهر في `output\Hadeeth-Setup.exe`.

يجب تثبيت WebView2 Runtime على الحاسوب. يتوفر عادةً مع Microsoft Edge، ويمكن تنزيله من موقع Microsoft الرسمي إذا لم يكن موجودًا.
