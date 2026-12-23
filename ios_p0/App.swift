import SwiftUI
import AVFoundation

final class ResultStore: ObservableObject {
    @Published var text: String = "Idle"
    @Published var running: Bool = false
}

struct ContentView: View {
    @StateObject var store = ResultStore()

    var body: some View {
        VStack(spacing: 14) {
            Text("KTV iOS P0 — demucs.cpp").font(.headline)
            Text("15 s clip, iPhone arm64, in-process").font(.footnote).foregroundStyle(.secondary)
            Button("Run demucs 15s test") { run() }
                .disabled(store.running)
                .buttonStyle(.borderedProminent)
            if store.running { ProgressView() }
            Text(store.text)
                .font(.system(.footnote, design: .monospaced))
                .textSelection(.enabled)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            Spacer()
        }
        .padding(20)
    }

    func run() {
        store.running = true
        store.text = "loading wav..."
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
                var out = [CChar](repeating: 0, count: 512)
                let rc = inter.withUnsafeBufferPointer { p -> Int32 in
                    ktv_p0_demucs(modelURL.path, p.baseAddress!, Int32(n), &out, Int32(out.count))
                }
                let s = String(cString: out)
                DispatchQueue.main.async {
                    store.text = "rc=\(rc) sr=\(fmt.sampleRate)Hz ch=\(ch) n=\(n)\n\(s)"
                    store.running = false
                }
            } catch {
                DispatchQueue.main.async { store.text = "wav err: \(error)"; store.running = false }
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
