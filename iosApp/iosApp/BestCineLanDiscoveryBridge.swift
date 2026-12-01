import Foundation
import Darwin
import Network
import ComposeApp

/// Ponte nativa Swift para descoberta de Smart TVs na rede Wi-Fi no iOS 14+:
/// 1) Obtém o IPv4 exato da interface Wi-Fi (`en0`) via `getifaddrs`, evitando
///    rotas de 4G/5G (`pdp_ip0`) ou VPN (`utun*`);
/// 2) Executa Bonjour/mDNS (`NetServiceBrowser` + `NetService`) no RunLoop principal,
///    o que aciona o diálogo oficial de permissão "Rede Local" do iOS sem exigir o
///    entitlement restrito de multicast e resolve os IPs das Smart TVs na LAN.
final class BestCineLanDiscoveryBridge: NSObject, BestCineIosLanDelegate {
    static let shared = BestCineLanDiscoveryBridge()

    private static let bonjourTypes: [String] = [
        "_airplay._tcp.",
        "_googlecast._tcp.",
        "_dial._tcp.",
        "_samsungmsf._tcp.",
        "_lg_smart_tv._tcp.",
        "_upnp._tcp.",
        "_mediarenderer._tcp.",
        "_http._tcp.",
    ]

    private var pathMonitor: NWPathMonitor?
    private let pathMonitorQueue = DispatchQueue(label: "com.bestcine.app.network.monitor", qos: .utility)
    private var lastNetworkSignature: String?

    static func register() {
        BestCineIosLanBridge.shared.register(delegate: BestCineLanDiscoveryBridge.shared)
        BestCineLanDiscoveryBridge.shared.startNetworkPathMonitor()
    }

    private func startNetworkPathMonitor() {
        guard pathMonitor == nil else { return }
        let monitor = NWPathMonitor()
        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            let isSatisfied = path.status == .satisfied
            var interfaces: [String] = []
            if path.usesInterfaceType(.wifi) { interfaces.append("wifi") }
            if path.usesInterfaceType(.cellular) { interfaces.append("cellular") }
            if path.usesInterfaceType(.wiredEthernet) { interfaces.append("wired") }
            let signature = "\(isSatisfied):\(interfaces.joined(separator: ","))"
            let previous = self.lastNetworkSignature
            self.lastNetworkSignature = signature
            if let previous, previous != signature, isSatisfied {
                BestCineIosNetworkBridge.shared.onNetworkPathChanged()
            }
        }
        monitor.start(queue: pathMonitorQueue)
        pathMonitor = monitor
    }

    func wifiLanIpv4() -> String? {
        Self.resolveWifiLanIpv4()
    }

    func discoverBonjourHostIps(timeoutMs: Int64, callback: BestCineIosBonjourCallback) {
        discoverBonjourIps(timeoutMs: timeoutMs) { ips in
            callback.onIpsDiscovered(ips: ips)
        }
    }

    private static func resolveWifiLanIpv4() -> String? {
        var ifaddrPointer: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddrPointer) == 0, let firstAddr = ifaddrPointer else {
            return nil
        }
        defer { freeifaddrs(ifaddrPointer) }

        var bestIp: String?
        var bestScore = 0
        var cursor: UnsafeMutablePointer<ifaddrs>? = firstAddr

        while let ptr = cursor {
            let interface = ptr.pointee
            let flags = Int32(interface.ifa_flags)
            let isUp = (flags & IFF_UP) != 0
            let isLoopback = (flags & IFF_LOOPBACK) != 0
            if isUp && !isLoopback, let addr = interface.ifa_addr, addr.pointee.sa_family == UInt8(AF_INET) {
                let name = String(cString: interface.ifa_name).lowercased()
                var hostBuf = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                let rc = getnameinfo(
                    addr,
                    socklen_t(addr.pointee.sa_len),
                    &hostBuf,
                    socklen_t(hostBuf.count),
                    nil,
                    0,
                    NI_NUMERICHOST
                )
                if rc == 0 {
                    let ip = String(cString: hostBuf)
                    let score = scoreInterface(name: name, ip: ip)
                    if score > bestScore {
                        bestScore = score
                        bestIp = ip
                    }
                }
            }
            cursor = interface.ifa_next
        }
        return bestIp
    }

    private static func scoreInterface(name: String, ip: String) -> Int {
        if name.hasPrefix("lo") ||
            name.hasPrefix("pdp_ip") ||
            name.hasPrefix("utun") ||
            name.hasPrefix("tun") ||
            name.hasPrefix("ppp") ||
            name.hasPrefix("ipsec") ||
            name.hasPrefix("awdl") ||
            name.hasPrefix("llw") ||
            name.hasPrefix("bridge") ||
            name.hasPrefix("anpi") {
            return 0
        }
        let octets = ip.split(separator: ".").compactMap { Int($0) }
        guard octets.count == 4 else { return 0 }
        let a = octets[0], b = octets[1]
        if a == 0 || a == 127 || (a == 169 && b == 254) || (a == 100 && (64...127).contains(b)) || a >= 224 {
            return 0
        }
        let isPrivate = (a == 192 && b == 168) || a == 10 || (a == 172 && (16...31).contains(b))
        let privBonus = isPrivate ? 100 : 10
        let ifaceBonus: Int
        if name == "en0" {
            ifaceBonus = 50
        } else if name.hasPrefix("en") {
            ifaceBonus = 35
        } else {
            ifaceBonus = 15
        }
        return privBonus + ifaceBonus
    }

    private func discoverBonjourIps(timeoutMs: Int64, completion: @escaping ([String]) -> Void) {
        let clampedMs = max(800, min(timeoutMs, 3500))
        DispatchQueue.main.async {
            let session = BonjourScanSession(types: Self.bonjourTypes, timeoutMs: clampedMs, completion: completion)
            session.start()
        }
    }
}

private final class BonjourScanSession: NSObject, NetServiceBrowserDelegate, NetServiceDelegate {
    private let types: [String]
    private let timeoutMs: Int64
    private let completion: ([String]) -> Void

    private var browsers: [NetServiceBrowser] = []
    private var resolvingServices: [NetService] = []
    private var discoveredIps = Set<String>()
    private var finished = false
    private var selfRetain: BonjourScanSession?

    init(types: [String], timeoutMs: Int64, completion: @escaping ([String]) -> Void) {
        self.types = types
        self.timeoutMs = timeoutMs
        self.completion = completion
    }

    func start() {
        selfRetain = self
        for type in types {
            let browser = NetServiceBrowser()
            browser.delegate = self
            browser.includesPeerToPeer = false
            browser.searchForServices(ofType: type, inDomain: "local.")
            browsers.append(browser)
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(Int(timeoutMs))) { [weak self] in
            self?.finish()
        }
    }

    private func finish() {
        guard !finished else { return }
        finished = true
        for browser in browsers {
            browser.stop()
            browser.delegate = nil
        }
        browsers.removeAll()
        for service in resolvingServices {
            service.stop()
            service.delegate = nil
        }
        resolvingServices.removeAll()
        let result = Array(discoveredIps)
        completion(result)
        selfRetain = nil
    }

    func netServiceBrowser(_ browser: NetServiceBrowser, didFind service: NetService, moreComing: Bool) {
        guard !finished else { return }
        service.delegate = self
        resolvingServices.append(service)
        service.resolve(withTimeout: 2.0)
    }

    func netServiceDidResolveAddress(_ sender: NetService) {
        guard !finished, let addresses = sender.addresses else { return }
        for data in addresses {
            if let ip = extractIpv4(from: data) {
                discoveredIps.insert(ip)
            }
        }
    }

    private func extractIpv4(from data: Data) -> String? {
        return data.withUnsafeBytes { rawBuffer -> String? in
            guard rawBuffer.count >= MemoryLayout<sockaddr_in>.size,
                  let base = rawBuffer.baseAddress else { return nil }
            let sa = base.assumingMemoryBound(to: sockaddr.self).pointee
            guard sa.sa_family == UInt8(AF_INET) else { return nil }
            var sin = base.assumingMemoryBound(to: sockaddr_in.self).pointee
            var buf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
            guard inet_ntop(AF_INET, &sin.sin_addr, &buf, socklen_t(INET_ADDRSTRLEN)) != nil else {
                return nil
            }
            let ip = String(cString: buf)
            let octets = ip.split(separator: ".").compactMap { Int($0) }
            guard octets.count == 4 else { return nil }
            let a = octets[0], b = octets[1]
            if a == 0 || a == 127 || (a == 169 && b == 254) || a >= 224 {
                return nil
            }
            return ip
        }
    }
}
