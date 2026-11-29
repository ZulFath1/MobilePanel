use rand::Rng;
use std::net::{IpAddr, Ipv4Addr, UdpSocket};
use std::path::PathBuf;

const ALPHABET: &[u8] = b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

pub fn is_private_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_private_ipv4(v4),
        IpAddr::V6(v6) => {
            if v6.is_loopback() {
                return true;
            }
            if let Some(v4) = v6.to_ipv4_mapped() {
                return is_private_ipv4(v4);
            }
            // Unique local IPv6 fc00::/7 or link-local fe80::/10
            let seg0 = v6.segments()[0];
            (seg0 & 0xfe00) == 0xfc00 || (seg0 & 0xffc0) == 0xfe80
        }
    }
}

pub fn is_private_ipv4(v4: Ipv4Addr) -> bool {
    if v4.is_loopback() || v4.is_private() || v4.is_link_local() {
        return true;
    }
    // Tailscale / CGNAT 100.64.0.0/10
    let o = v4.octets();
    o[0] == 100 && (64..=127).contains(&o[1])
}

/// Detects the primary private LAN IPv4 address without sending any network packets.
pub fn detect_local_ipv4() -> Option<String> {
    for probe in ["192.168.0.1:80", "10.255.255.254:80", "172.16.0.1:80"] {
        if let Ok(sock) = UdpSocket::bind("0.0.0.0:0") {
            if sock.connect(probe).is_ok() {
                if let Ok(local) = sock.local_addr() {
                    if let IpAddr::V4(v4) = local.ip() {
                        if !v4.is_loopback() && is_private_ipv4(v4) {
                            return Some(v4.to_string());
                        }
                    }
                }
            }
        }
    }
    None
}

pub fn pair_code_path() -> Option<PathBuf> {
    std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|d| d.join("wifi-pair-code.txt")))
}

/// Loads or creates a persistent 12-character Wi-Fi pair code (`XXXX-XXXX-XXXX`) next to the exe.
pub fn load_or_create_pair_code() -> String {
    if let Some(path) = pair_code_path() {
        if let Ok(existing) = std::fs::read_to_string(&path) {
            let clean = normalize_code(&existing);
            if clean.len() >= 12 {
                return clean;
            }
        }
        let generated = generate_pair_code();
        let _ = std::fs::write(&path, &generated);
        return generated;
    }
    generate_pair_code()
}

pub fn generate_pair_code() -> String {
    let mut rng = rand::rng();
    let mut raw = String::with_capacity(14);
    for i in 0..12 {
        if i == 4 || i == 8 {
            raw.push('-');
        }
        let idx = rng.random_range(0..ALPHABET.len());
        raw.push(ALPHABET[idx] as char);
    }
    raw
}

pub fn normalize_code(s: &str) -> String {
    s.trim().to_ascii_uppercase()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_private_and_rejects_public_ips() {
        assert!(is_private_ip(IpAddr::V4(Ipv4Addr::new(127, 0, 0, 1))));
        assert!(is_private_ip(IpAddr::V4(Ipv4Addr::new(192, 168, 1, 42))));
        assert!(is_private_ip(IpAddr::V4(Ipv4Addr::new(10, 0, 0, 5))));
        assert!(is_private_ip(IpAddr::V4(Ipv4Addr::new(172, 16, 0, 2))));
        assert!(is_private_ip(IpAddr::V4(Ipv4Addr::new(100, 100, 1, 2))));
        assert!(!is_private_ip(IpAddr::V4(Ipv4Addr::new(8, 8, 8, 8))));
        assert!(!is_private_ip(IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1))));
    }

    #[test]
    fn generates_formatted_pair_code() {
        let code = generate_pair_code();
        assert_eq!(code.len(), 14);
        assert_eq!(&code[4..5], "-");
        assert_eq!(&code[9..10], "-");
    }
}
