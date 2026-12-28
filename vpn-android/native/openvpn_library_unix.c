//go:build nuvio_windows_vpn && !android && (darwin || linux)

#include "openvpn_library_unix.h"

#include <dlfcn.h>

/* Exported by openvpn_library_unix.go. */
extern int nuvioOpenVPNConfigure(uintptr_t, uintptr_t, uintptr_t, uintptr_t, uintptr_t, uintptr_t);
extern int nuvioOpenVPNPacket(uintptr_t, uintptr_t, uintptr_t);
extern void nuvioOpenVPNEvent(uintptr_t, uintptr_t, uintptr_t);

int nuvio_library_open(const char *path, nuvio_ovpn3_library *library) {
    void *handle = dlopen(path, RTLD_NOW | RTLD_LOCAL);
    if (!handle) return 0;
    library->handle = handle;
    *(void **)&library->eval = dlsym(handle, "nuvio_ovpn3_eval");
    *(void **)&library->create = dlsym(handle, "nuvio_ovpn3_create");
    *(void **)&library->run = dlsym(handle, "nuvio_ovpn3_run");
    *(void **)&library->send = dlsym(handle, "nuvio_ovpn3_send");
    *(void **)&library->stop = dlsym(handle, "nuvio_ovpn3_stop");
    *(void **)&library->free_session = dlsym(handle, "nuvio_ovpn3_free");
    if (library->eval && library->create && library->run && library->send && library->stop && library->free_session) return 1;
    nuvio_library_close(library);
    return 0;
}

void nuvio_library_close(nuvio_ovpn3_library *library) {
    if (library->handle) dlclose(library->handle);
    library->handle = NULL;
}

int nuvio_library_eval(nuvio_ovpn3_library *library, const uint8_t *profile, size_t length, int cert_optional, int legacy_cbc) {
    return library->eval(profile, length, cert_optional, legacy_cbc);
}

uintptr_t nuvio_library_create(nuvio_ovpn3_library *library, const uint8_t *profile, size_t length, int cert_optional,
                               int legacy_cbc, const char *username, const char *password, uintptr_t owner,
                               uintptr_t configure, uintptr_t packet, uintptr_t event) {
    nuvio_ovpn3_callbacks callbacks;
    callbacks.owner = (void *)owner;
    *(uintptr_t *)&callbacks.configure = configure;
    *(uintptr_t *)&callbacks.packet = packet;
    *(uintptr_t *)&callbacks.event = event;
    return (uintptr_t)library->create(profile, length, cert_optional, legacy_cbc, username, password, &callbacks);
}

void nuvio_library_run(nuvio_ovpn3_library *library, uintptr_t session) { library->run((nuvio_ovpn3_session *)session); }
void nuvio_library_stop(nuvio_ovpn3_library *library, uintptr_t session) { library->stop((nuvio_ovpn3_session *)session); }
void nuvio_library_free(nuvio_ovpn3_library *library, uintptr_t session) { library->free_session((nuvio_ovpn3_session *)session); }

int nuvio_library_send(nuvio_ovpn3_library *library, uintptr_t session, const uint8_t *packet, size_t length) {
    return library->send((nuvio_ovpn3_session *)session, packet, length);
}

static int configure_callback(void *owner, const char *const addresses[], size_t address_count,
                              const char *const dns[], size_t dns_count, unsigned mtu) {
    return nuvioOpenVPNConfigure((uintptr_t)owner, (uintptr_t)addresses, address_count, (uintptr_t)dns, dns_count, mtu);
}

static int packet_callback(void *owner, const uint8_t *packet, size_t length) {
    return nuvioOpenVPNPacket((uintptr_t)owner, (uintptr_t)packet, length);
}

static void event_callback(void *owner, enum nuvio_ovpn3_event event, uint64_t generation) {
    nuvioOpenVPNEvent((uintptr_t)owner, (uintptr_t)event, (uintptr_t)generation);
}

uintptr_t nuvio_configure_callback(void) { return (uintptr_t)configure_callback; }
uintptr_t nuvio_packet_callback(void) { return (uintptr_t)packet_callback; }
uintptr_t nuvio_event_callback(void) { return (uintptr_t)event_callback; }
