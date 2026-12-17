package android.webkit;

public final class TestPageError extends WebResourceError {
    public int getErrorCode(){return WebViewClient.ERROR_TIMEOUT;}
    public CharSequence getDescription(){return "timeout";}
}
