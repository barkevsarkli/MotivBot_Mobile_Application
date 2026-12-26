import SwiftUI
import UIKit

/// A drag that begins only when the finger moves sideways, so the page still scrolls when a vertical swipe starts
/// on the view. SwiftUI's `DragGesture` stops the scroll view even when it ignores the movement.
struct HorizontalPan: UIGestureRecognizerRepresentable {
    struct Value {
        /// Where the finger is, in the view's own coordinates.
        let location: CGPoint
        /// How far it moved to the right; negative to the left.
        let translation: CGFloat
        /// Where a flick would come to rest, as `DragGesture.Value.predictedEndTranslation`.
        let predictedTranslation: CGFloat
    }

    var isEnabled = true
    let onChanged: (Value) -> Void
    /// Nil when the system cancelled the drag.
    let onEnded: (Value?) -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let recognizer = UIPanGestureRecognizer()
        recognizer.maximumNumberOfTouches = 1
        recognizer.delegate = context.coordinator
        return recognizer
    }

    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        recognizer.isEnabled = isEnabled
    }

    func handleUIGestureRecognizerAction(_ recognizer: UIPanGestureRecognizer, context: Context) {
        let translation = recognizer.translation(in: recognizer.view).x
        let value = Value(
            location: context.converter.localLocation,
            translation: translation,
            predictedTranslation: translation + recognizer.velocity(in: recognizer.view).x * 0.25
        )
        switch recognizer.state {
        case .began, .changed: onChanged(value)
        case .ended: onEnded(value)
        case .cancelled, .failed: onEnded(nil)
        default: break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? UIPanGestureRecognizer else { return true }
            let velocity = pan.velocity(in: pan.view)
            return abs(velocity.x) > abs(velocity.y)
        }
    }
}
