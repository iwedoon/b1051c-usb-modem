package android.net;
public abstract class NetworkAgent {
  public NetworkAgent(android.content.Context c, android.os.Looper l, String tag, NetworkCapabilities nc, LinkProperties lp, NetworkScore s, NetworkAgentConfig cfg, NetworkProvider p) {}
  public Network register(){ return null; } public void markConnected(){} public void unregister(){}
  public void onNetworkUnwanted(){} public void onValidationStatus(int status, Uri redirect){}
}
