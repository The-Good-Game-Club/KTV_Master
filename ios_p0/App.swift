import SwiftUI
import AVFoundation

func p0LogURL() -> URL {
    let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    return dir.appendingPathComponent("p0log.txt")
}

func p0Log(_ s: String) {
    let url = p0LogURL()
    let line = "[\(Timestamp.now())] \(s)\n"
    if let h = try? FileHandle(forWritingTo: url) {
        defer { try? h.close() }
        h.seekToEndOfFile()
        if let d = line.data(using: .utf8) { h.write(d) }
    } else {
        try? line.data(using: .utf8)?.write(to: url)
    }
}

func p0ReadLog() -> String {
    guard let s = try? String(contentsOf: p0LogURL(), encoding: .utf8) else { return "(no log yet)" }
    let lines = s.split(separator: "\n")
    return lines.suffix(120).joined(separator: "\n")
}

enum Timestamp {
    static func now() -> String {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f.string(from: Date())
    }
}

func p0DeviceInfo() -> String {
    var u = utsname()
    uname(&u)
    let machine = withUnsafePointer(to: &u.machine) { p in
        p.withMemoryRebound(to: CChar.self, capacity: 256) { String(cString: $0) }
    }
    let ramGB = Double(ProcessInfo.processInfo.physicalMemory) / 1073741824.0
    return "device=\(machine) ram=\(String(format: "%.1f", ramGB))GB"
}

final class ResultStore: ObservableObject {
    @Published var text: String = "Idle"
    @Published var logText: String = ""
    @Published var running: Bool = false
}

struct ContentView: View {
    @StateObject var store = ResultStore()

    var body: some View {
        VStack(spacing: 10) {
            Text("KTV iOS P0 v2 — demucs.cpp").font(.headline)
            Text("15 s clip, iPhone arm64, in-process").font(.footnote).foregroundStyle(.secondary)
            Text(p0DeviceInfo()).font(.system(.caption, design: .monospaced))
            Button("Run demucs 15s test") { run() }
                .disabled(store.running)
                .buttonStyle(.borderedProminent)
            if store.running { ProgressView() }
            Text(store.text)
                .font(.system(.footnote, design: .monospaced))
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text("Last log (survives crash):")
                .font(.caption).frame(maxWidth: .infinity, alignment: .leading)
            ScrollView {
                Text(store.logText)
                    .font(.system(size: 11, design: .monospaced))
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: .infinity)
        }
        .padding(14)
        .onAppear {
            ktv_p0_install_signal_log(p0LogURL().path)
            store.logText = p0ReadLog()
        }
    }

    func run() {
        store.running = true
        store.text = "running..."
        p0Log("=== v2 run start \(p0DeviceInfo()) ===")
        DispatchQueue.global(qos: .userInitiated).async {
            guard let wavURL = Bundle.main.url(forResource: "test15", withExtension: "wav") else {
                DispatchQueue.main.async { store.text = "missing test15.wav"; store.running = false }
                return
            }
            guard let modelURL = Bundle.main.url(forResource: "demucs", withExtension: "bin") else {
                DispatchQueue.main.async { store.text = "missing demucs.bin"; store.running = false }
                return
            }
            do {
                let file = try AVAudioFile(forReading: wavURL)
                let fmt = file.processingFormat
                let frameCount = AVAudioFrameCount(file.length)
                guard let buf = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: frameCount) else {
                    DispatchQueue.main.async { store.text = "no pcm buffer"; store.running = false }
                    return
                }
                try file.read(into: buf)
                let ch = Int(fmt.channelCount)
                let n = Int(buf.frameLength)
                guard let data = buf.floatChannelData else {
                    DispatchQueue.main.async { store.text = "no floatChannelData"; store.running = false }
                    return
                }
                var inter = [Float](repeating: 0, count: n * 2)
                for i in 0..<n {
                    let l = data[0][i]
                    let r = ch > 1 ? data[1][i] : l
                    inter[2 * i] = l
                    inter[2 * i + 1] = r
                }
                p0Log("wav_loaded sr=\(fmt.sampleRate) ch=\(ch) frames=\(n)")
                DispatchQueue.main.async { store.logText = p0ReadLog() }
                var out = [CChar](repeating: 0, count: 512)
                let rc = inter.withUnsafeBufferPointer { p -> Int32 in
                    ktv_p0_demucs(modelURL.path, p.baseAddress!, Int32(n), p0LogURL().path, &out, Int32(out.count))
                }
                let s = String(cString: out)
                DispatchQueue.main.async {
                    store.text = "rc=\(rc) sr=\(fmt.sampleRate)Hz ch=\(ch) n=\(n)\n\(s)"
                    store.logText = p0ReadLog()
                    store.running = false
                }
            } catch {
                p0Log("wav_err \(error)")
                DispatchQueue.main.async { store.text = "wav err: \(error)"; store.logText = p0ReadLog(); store.running = false }
            }
        }
    }
}

@main
struct KTVP0App: App {
    var body: some Scene {
        WindowGroup { ContentView() }
    }
}
