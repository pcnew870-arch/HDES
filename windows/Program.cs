using System.Diagnostics;
using System.Drawing;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

ApplicationConfiguration.Initialize();
Application.Run(new HadeethWindow());

internal sealed class HadeethWindow : Form
{
    private static readonly Uri SiteUri = new("https://omarprogarmmer.github.io/HDEES/");
    private readonly WebView2 browser = new() { Dock = DockStyle.Fill };
    private readonly Button backButton = new() { Text = "رجوع", AutoSize = true };
    private readonly Button reloadButton = new() { Text = "تحديث", AutoSize = true };

    public HadeethWindow()
    {
        Text = "حديث";
        Width = 1200;
        Height = 800;
        MinimumSize = new Size(800, 600);
        StartPosition = FormStartPosition.CenterScreen;
        RightToLeft = RightToLeft.Yes;
        RightToLeftLayout = true;

        var toolbar = new FlowLayoutPanel
        {
            Dock = DockStyle.Top,
            Height = 48,
            Padding = new Padding(8),
            FlowDirection = FlowDirection.RightToLeft,
            WrapContents = false
        };
        toolbar.Controls.Add(new Label
        {
            Text = "حديث",
            AutoSize = true,
            Font = new Font(Font, FontStyle.Bold),
            Padding = new Padding(8, 7, 16, 0)
        });
        toolbar.Controls.Add(reloadButton);
        toolbar.Controls.Add(backButton);

        Controls.Add(browser);
        Controls.Add(toolbar);

        backButton.Click += (_, _) =>
        {
            if (browser.CoreWebView2?.CanGoBack == true) browser.CoreWebView2.GoBack();
        };
        reloadButton.Click += (_, _) => browser.CoreWebView2?.Reload();
        Shown += InitializeBrowserAsync;
    }

    private async void InitializeBrowserAsync(object? sender, EventArgs e)
    {
        try
        {
            await browser.EnsureCoreWebView2Async();
            browser.CoreWebView2.NavigationStarting += HandleNavigationStarting;
            browser.CoreWebView2.NewWindowRequested += HandleNewWindowRequested;
            browser.CoreWebView2.Navigate(SiteUri.ToString());
        }
        catch (Exception error)
        {
            MessageBox.Show(
                this,
                "تعذر تشغيل عارض الموقع. تأكد من تثبيت Microsoft Edge WebView2 Runtime واتصال الإنترنت.\n\n" + error.Message,
                "تعذر فتح حديث",
                MessageBoxButtons.OK,
                MessageBoxIcon.Error);
        }
    }

    private static bool IsAppPage(string address)
    {
        return Uri.TryCreate(address, UriKind.Absolute, out var uri) &&
            uri.Scheme.Equals(SiteUri.Scheme, StringComparison.OrdinalIgnoreCase) &&
            uri.Host.Equals(SiteUri.Host, StringComparison.OrdinalIgnoreCase) &&
            uri.Port == SiteUri.Port &&
            string.IsNullOrEmpty(uri.UserInfo);
    }

    private void HandleNavigationStarting(object? sender, CoreWebView2NavigationStartingEventArgs e)
    {
        if (IsAppPage(e.Uri)) return;
        e.Cancel = true;
        OpenExternalAddress(e.Uri);
    }

    private void HandleNewWindowRequested(object? sender, CoreWebView2NewWindowRequestedEventArgs e)
    {
        e.Handled = true;
        if (IsAppPage(e.Uri))
        {
            browser.CoreWebView2.Navigate(e.Uri);
            return;
        }
        OpenExternalAddress(e.Uri);
    }

    private void OpenExternalAddress(string address)
    {
        if (!Uri.TryCreate(address, UriKind.Absolute, out var uri) ||
            (uri.Scheme != Uri.UriSchemeHttps &&
             uri.Scheme != Uri.UriSchemeHttp &&
             uri.Scheme != Uri.UriSchemeMailto))
        {
            return;
        }

        try
        {
            Process.Start(new ProcessStartInfo(address) { UseShellExecute = true });
        }
        catch (Exception error)
        {
            MessageBox.Show(this, error.Message, "تعذر فتح الرابط", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }
}
