import Foundation

extension FileManager {
    var documentsDir: URL {
        return urls(for: .documentDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory())
    }
}