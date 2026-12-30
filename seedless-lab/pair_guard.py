# SPDX-License-Identifier: GPL-3.0-or-later
session=Path("core/src/wifi/wifi_session.cpp")
# Only the same-device session has a zero interface and both endpoints on loopback.
edit(session,'std::string quote(const char* value)', '''std::atomic<bool> lab_pair{false};
std::atomic<bool> lab_link{false};
std::atomic<uint64_t> lab_until{0};
void lab_traffic()
{
    if (lab_pair.load(std::memory_order_relaxed))
        lab_until.store(elapsed_ms()+2500, std::memory_order_release);
}
int lab_guard_state()
{
    if (!lab_pair.load(std::memory_order_acquire)) return 0;
    if (!lab_link.load(std::memory_order_acquire)) return 2;
    const auto until=lab_until.load(std::memory_order_acquire);
    return until && elapsed_ms()<until ? 1 : 0;
}

std::string quote(const char* value)''')
edit(session,'    value.lan = std::make_shared<melonDS::LAN>();','''    lab_link=false;
    lab_until=0;
    lab_pair=group && group->Index==0 && group->LocalAddress==htonl(INADDR_LOOPBACK)
        && group->OwnerAddress==group->LocalAddress && maximum==2;
    value.lan = std::make_shared<melonDS::LAN>();''')
edit(session,'    value.stop();\n    return 0;', '    value.stop();\n    lab_pair=false;\n    return 0;')
edit(session,'        const auto wm = lan ? lan->GetWMServiceInfo() : melonDS::WMServiceInfo{};',r'''        const auto wm = lan ? lan->GetWMServiceInfo() : melonDS::WMServiceInfo{};
        if (lab_pair) lab_link=enabled && wm.Session && wm.Peers && !wm.Terminal && error.empty();''')
edit(session,r'             << ",\"wm_session\":" << wm.Session',r'''             << ",\"lab_guard\":" << lab_guard_state()
             << ",\"wm_session\":" << wm.Session''')
edit(session,'    if (result > 0) value.sent++;','    if (result > 0) { value.sent++; lab_traffic(); }')
edit(session,'    if (result > 0 || result == -2) value.received++;','    if (result > 0 || result == -2) { value.received++; lab_traffic(); }')
edit(session,'    value.replies += __builtin_popcount(result);','    if(result) lab_traffic();\n    value.replies += __builtin_popcount(result);')
edit(session,'    if (sent) { ++value.sent;', '    if (sent) { lab_traffic(); ++value.sent;')
edit(session,'    if (received > 0) ++value.received;', '    if (received > 0) { lab_traffic(); ++value.received; }')
edit(session,'            if (received_packet) wake.notify_all();','            if (received_packet) { lab_traffic(); wake.notify_all(); }')
edit(session,'extern "C" int seedless_mp_stop()', '''extern "C" int lab_pair_guard() { return lab_guard_state(); }
extern "C" int seedless_mp_stop()''')
if 'pacer' in globals():
    edit(pacer,'extern int lab_wfc_busy(void);','extern int lab_wfc_busy(void);\nextern int lab_pair_guard(void);')
    edit(pacer,'if (nds->config.fast_forward && lab_wfc_busy()) return DEFAULT_STEP;', 'if (nds->config.fast_forward && (lab_wfc_busy() || lab_pair_guard())) return DEFAULT_STEP;')
