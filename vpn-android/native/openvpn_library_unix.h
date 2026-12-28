/* Loads the OpenVPN 3 engine beside the helper on macOS and Linux. Windows does this in Go. */
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "../openvpn/windows/nuvio_openvpn3.h"

typedef struct nuvio_ovpn3_library {
    void *handle;
    int (*eval)(const uint8_t *, size_t, int, int);
    nuvio_ovpn3_session *(*create)(const uint8_t *, size_t, int, int, const char *, const char *, const nuvio_ovpn3_callbacks *);
    int (*run)(nuvio_ovpn3_session *);
    int (*send)(nuvio_ovpn3_session *, const uint8_t *, size_t);
    void (*stop)(nuvio_ovpn3_session *);
    void (*free_session)(nuvio_ovpn3_session *);
} nuvio_ovpn3_library;

int nuvio_library_open(const char *path, nuvio_ovpn3_library *library);
void nuvio_library_close(nuvio_ovpn3_library *library);
int nuvio_library_eval(nuvio_ovpn3_library *library, const uint8_t *profile, size_t length, int cert_optional, int legacy_cbc);
uintptr_t nuvio_library_create(nuvio_ovpn3_library *library, const uint8_t *profile, size_t length, int cert_optional,
                               int legacy_cbc, const char *username, const char *password, uintptr_t owner,
                               uintptr_t configure, uintptr_t packet, uintptr_t event);
void nuvio_library_run(nuvio_ovpn3_library *library, uintptr_t session);
void nuvio_library_stop(nuvio_ovpn3_library *library, uintptr_t session);
void nuvio_library_free(nuvio_ovpn3_library *library, uintptr_t session);
int nuvio_library_send(nuvio_ovpn3_library *library, uintptr_t session, const uint8_t *packet, size_t length);

uintptr_t nuvio_configure_callback(void);
uintptr_t nuvio_packet_callback(void);
uintptr_t nuvio_event_callback(void);
