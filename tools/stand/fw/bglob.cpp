int g_restarts = 0; HostESP ESP; std::map<std::string, std::string> g_fs; size_t g_fsTotal = 900 * 1024; bool g_fsFail = false;
HostFS LittleFS; std::vector<HostConn*> g_pendingConns; HostWiFiFull WiFiF; HostMDNS MDNS;
