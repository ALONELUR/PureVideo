import Foundation
import CoreGraphics
import ImageIO

// PureVideo — C1 "Dual-Layer Optical Prism" PICO OS 6 3D Spatial Icon Generator
// Pure mathematical CoreGraphics vector rendering in Display P3 (1024x1024 RGBA PNGs).
// Output layers (background -> foreground):
//   0. artwork/ObsidianBase.png   — Full-bleed matte obsidian disc + concentric recessed dark optical cavity
//   1. artwork/SmokedPrism.png    — Back translucent smoked optical glass prism (binocular left parallax offset)
//   2. artwork/PlatinumPrism.png  — Front sculpted solid platinum prism (floating right parallax offset)

let canvasSize: CGFloat = 1024
let canvasRect = CGRect(x: 0, y: 0, width: canvasSize, height: canvasSize)
let center = CGPoint(x: 512, y: 512)
let p3 = CGColorSpace(name: CGColorSpace.displayP3)!

func p3Color(_ r: CGFloat, _ g: CGFloat, _ b: CGFloat, _ a: CGFloat = 1.0) -> CGColor {
    CGColor(colorSpace: p3, components: [r / 255.0, g / 255.0, b / 255.0, a])!
}

func makeContext() -> CGContext {
    let ctx = CGContext(
        data: nil,
        width: Int(canvasSize),
        height: Int(canvasSize),
        bitsPerComponent: 8,
        bytesPerRow: Int(canvasSize) * 4,
        space: p3,
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
    )!
    ctx.setAllowsAntialiasing(true)
    ctx.setShouldAntialias(true)
    ctx.interpolationQuality = .high
    return ctx
}

func saveLayer(_ name: String, clipToCircle: Bool = true, _ paint: (CGContext) -> Void) {
    let ctx = makeContext()
    if clipToCircle {
        ctx.addEllipse(in: canvasRect)
        ctx.clip()
    }
    paint(ctx)
    let outURL = URL(fileURLWithPath: "artwork/\(name).png")
    let dest = CGImageDestinationCreateWithURL(outURL as CFURL, "public.png" as CFString, 1, nil)!
    CGImageDestinationAddImage(dest, ctx.makeImage()!, nil)
    precondition(CGImageDestinationFinalize(dest), "Failed to write artwork/\(name).png")
}

func fillLinearGradient(
    _ ctx: CGContext,
    in path: CGPath,
    colors: [CGColor],
    locations: [CGFloat]? = nil,
    start: CGPoint,
    end: CGPoint
) {
    ctx.saveGState()
    ctx.addPath(path)
    ctx.clip()
    let grad = CGGradient(colorsSpace: p3, colors: colors as CFArray, locations: locations)!
    ctx.drawLinearGradient(grad, start: start, end: end, options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
    ctx.restoreGState()
}

func fillRadialGradient(
    _ ctx: CGContext,
    in path: CGPath,
    colors: [CGColor],
    locations: [CGFloat],
    startCenter: CGPoint,
    startRadius: CGFloat,
    endCenter: CGPoint,
    endRadius: CGFloat
) {
    ctx.saveGState()
    ctx.addPath(path)
    ctx.clip()
    let grad = CGGradient(colorsSpace: p3, colors: colors as CFArray, locations: locations)!
    ctx.drawRadialGradient(
        grad,
        startCenter: startCenter,
        startRadius: startRadius,
        endCenter: endCenter,
        endRadius: endRadius,
        options: [.drawsBeforeStartLocation, .drawsAfterEndLocation]
    )
    ctx.restoreGState()
}

// Rounded equilateral optical prism path (symmetric around y = 512, C1-continuous circular fillets)
// Scaled strictly by 1024 / 720 from the approved C1 benchmark.
func roundedPrismPath(leftX: CGFloat, rightX: CGFloat, halfHeight: CGFloat, cornerRadius: CGFloat) -> CGPath {
    let pTopLeft = CGPoint(x: leftX, y: 512 + halfHeight)
    let pBotLeft = CGPoint(x: leftX, y: 512 - halfHeight)
    let pRight   = CGPoint(x: rightX, y: 512)
    let midLeft  = CGPoint(x: leftX, y: 512)

    let path = CGMutablePath()
    path.move(to: midLeft)
    path.addArc(tangent1End: pTopLeft, tangent2End: pRight, radius: cornerRadius)
    path.addArc(tangent1End: pRight, tangent2End: pBotLeft, radius: cornerRadius)
    path.addArc(tangent1End: pBotLeft, tangent2End: pTopLeft, radius: cornerRadius)
    path.closeSubpath()
    return path
}

// Exact C1 geometry scaled by S = 1024 / 720 = 1.422222...
let scale: CGFloat = 1024.0 / 720.0
let wellInset: CGFloat = 72.0 * scale             // 102.4 px
let wellRect = canvasRect.insetBy(dx: wellInset, dy: wellInset)

let prismHalfH: CGFloat = 165.0 * scale           // 234.67 px
let prismCornerR: CGFloat = 15.0 * scale          // 21.33 px
let frontLeftX: CGFloat = 512.0 + (435.0 - 512.0) * scale   // 402.49 px
let frontRightX: CGFloat = 512.0 + (723.0 - 512.0) * scale  // 812.09 px
let parallaxShiftX: CGFloat = 62.0 * scale                  // 88.18 px
let backLeftX: CGFloat = frontLeftX - parallaxShiftX        // 314.31 px
let backRightX: CGFloat = frontRightX - parallaxShiftX      // 723.91 px

let backPrismPath = roundedPrismPath(
    leftX: backLeftX,
    rightX: backRightX,
    halfHeight: prismHalfH,
    cornerRadius: prismCornerR
)
let frontPrismPath = roundedPrismPath(
    leftX: frontLeftX,
    rightX: frontRightX,
    halfHeight: prismHalfH,
    cornerRadius: prismCornerR
)

// ============================================================================
// LAYER 0 — ObsidianBase.png
// Matte deep obsidian chassis + soft top studio sheen + subtle bottom bounce +
// precision metallic outer bevel + concentric recessed dark optical cavity.
// ============================================================================
saveLayer("ObsidianBase", clipToCircle: true) { ctx in
    let discPath = CGPath(ellipseIn: canvasRect, transform: nil)

    // 1. Matte deep obsidian vertical gradient (#2E323A -> #17191E -> #0B0C0F)
    fillLinearGradient(
        ctx,
        in: discPath,
        colors: [
            p3Color(46, 50, 58, 1.0),   // #2E323A (top)
            p3Color(23, 25, 30, 1.0),   // #17191E (mid)
            p3Color(11, 12, 15, 1.0)    // #0B0C0F (bottom)
        ],
        locations: [0.0, 0.50, 1.0],
        start: CGPoint(x: 512, y: 1024),
        end: CGPoint(x: 512, y: 0)
    )

    // 2. Restrained top soft studio light on the outer bezel
    fillRadialGradient(
        ctx,
        in: discPath,
        colors: [
            p3Color(168, 178, 198, 0.22),
            p3Color(120, 128, 145, 0.08),
            p3Color(40, 44, 52, 0.0)
        ],
        locations: [0.0, 0.45, 1.0],
        startCenter: CGPoint(x: 512, y: 990),
        startRadius: 0,
        endCenter: CGPoint(x: 512, y: 840),
        endRadius: 540
    )

    // 3. Subtle bottom ambient reflection bounce
    fillRadialGradient(
        ctx,
        in: discPath,
        colors: [
            p3Color(110, 118, 136, 0.14),
            p3Color(60, 65, 76, 0.04),
            p3Color(20, 22, 28, 0.0)
        ],
        locations: [0.0, 0.55, 1.0],
        startCenter: CGPoint(x: 512, y: 34),
        startRadius: 0,
        endCenter: CGPoint(x: 512, y: 130),
        endRadius: 420
    )

    // 4. Precision metallic outer rim bevel highlight (crisp top catchlight fading to subtle bottom edge)
    ctx.saveGState()
    let outerBevelRect = canvasRect.insetBy(dx: 2.0, dy: 2.0)
    let outerBevelPath = CGPath(ellipseIn: outerBevelRect, transform: nil)
    ctx.addPath(outerBevelPath)
    ctx.setLineWidth(3.6)
    ctx.replacePathWithStrokedPath()
    ctx.clip()
    let bevelGrad = CGGradient(
        colorsSpace: p3,
        colors: [
            p3Color(235, 240, 248, 0.40),
            p3Color(175, 182, 195, 0.14),
            p3Color(120, 126, 138, 0.10),
            p3Color(185, 192, 205, 0.22)
        ] as CFArray,
        locations: [0.0, 0.35, 0.72, 1.0]
    )!
    ctx.drawLinearGradient(
        bevelGrad,
        start: CGPoint(x: 512, y: 1024),
        end: CGPoint(x: 512, y: 0),
        options: []
    )
    ctx.restoreGState()

    // 5. Concentric recessed dark optical cavity (inset ≈ 102.4px)
    let wellPath = CGPath(ellipseIn: wellRect, transform: nil)
    fillLinearGradient(
        ctx,
        in: wellPath,
        colors: [
            p3Color(32, 34, 40, 1.0),
            p3Color(21, 23, 28, 1.0),
            p3Color(18, 20, 25, 1.0),
            p3Color(24, 26, 32, 1.0)
        ],
        locations: [0.0, 0.40, 0.78, 1.0],
        start: CGPoint(x: 512, y: wellRect.maxY),
        end: CGPoint(x: 512, y: wellRect.minY)
    )

    // Subtle recessed inner vignette around the well wall for concave depth
    fillRadialGradient(
        ctx,
        in: wellPath,
        colors: [
            p3Color(0, 0, 0, 0.0),
            p3Color(0, 0, 0, 0.05),
            p3Color(0, 0, 0, 0.24)
        ],
        locations: [0.0, 0.78, 1.0],
        startCenter: center,
        startRadius: 0,
        endCenter: center,
        endRadius: wellRect.width * 0.5
    )

    // Fine 2.0px 8% white inner ring delineating the recessed optical cavity
    ctx.saveGState()
    ctx.addPath(wellPath)
    ctx.setStrokeColor(p3Color(255, 255, 255, 0.085))
    ctx.setLineWidth(2.0)
    ctx.strokePath()
    ctx.restoreGState()
}

// ============================================================================
// LAYER 1 — SmokedPrism.png
// Back smoked optical glass prism (micro left binocular parallax).
// Pre-composited over the #15171C obsidian cavity at alpha = 1.0 inside the prism
// so PICO OS 6's local SDF generator emits a full-precision 3D SDF (R/A = 0..255)
// while preserving the exact translucent smoked-glass luminance & cool silver rim.
// ============================================================================
saveLayer("SmokedPrism", clipToCircle: true) { ctx in
    // Soft elevation shadow beneath the smoked glass prism
    ctx.saveGState()
    ctx.setShadow(offset: CGSize(width: -4, height: -14), blur: 24, color: p3Color(0, 0, 0, 0.45))
    ctx.addPath(backPrismPath)
    ctx.setFillColor(p3Color(70, 74, 84, 1.0))
    ctx.fillPath()
    ctx.restoreGState()

    // Smoked optical glass gradient calibrated to C1 benchmark over #15171C dark well
    fillLinearGradient(
        ctx,
        in: backPrismPath,
        colors: [
            p3Color(98, 104, 116, 1.0),
            p3Color(72, 77, 88, 1.0),
            p3Color(58, 62, 72, 1.0)
        ],
        locations: [0.0, 0.50, 1.0],
        start: CGPoint(x: backLeftX, y: 512 + prismHalfH),
        end: CGPoint(x: backRightX - 40, y: 512 - prismHalfH)
    )

    // Crisp smoked-glass rim highlight (clipped inside prism for ultra-clean silhouette)
    ctx.saveGState()
    ctx.addPath(backPrismPath)
    ctx.clip()
    ctx.addPath(backPrismPath)
    ctx.setStrokeColor(p3Color(255, 255, 255, 0.30))
    ctx.setLineWidth(4.4) // inner half = 2.2px crisp smoked edge
    ctx.strokePath()
    ctx.restoreGState()
}

// ============================================================================
// LAYER 2 — PlatinumPrism.png
// Front solid sculpted platinum prism (micro right parallax + floating depth).
// ============================================================================
saveLayer("PlatinumPrism", clipToCircle: true) { ctx in
    // Sculptural floating shadow cast down-left onto the smoked glass & cavity
    ctx.saveGState()
    ctx.setShadow(offset: CGSize(width: -12, height: -18), blur: 32, color: p3Color(0, 0, 0, 0.56))
    ctx.addPath(frontPrismPath)
    ctx.setFillColor(p3Color(255, 255, 255, 1.0))
    ctx.fillPath()
    ctx.restoreGState()

    // High-purity silver-white platinum gradient (#FFFFFF -> #EEF1F6 -> #C2C8D2)
    fillLinearGradient(
        ctx,
        in: frontPrismPath,
        colors: [
            p3Color(255, 255, 255, 1.0), // #FFFFFF
            p3Color(238, 241, 246, 1.0), // #EEF1F6
            p3Color(194, 200, 210, 1.0)  // #C2C8D2
        ],
        locations: [0.0, 0.52, 1.0],
        start: CGPoint(x: frontLeftX + 12, y: 512 + prismHalfH - 12),
        end: CGPoint(x: frontRightX - 24, y: 512 - prismHalfH + 24)
    )

    // Subtle top-left specular metallic sheen
    fillRadialGradient(
        ctx,
        in: frontPrismPath,
        colors: [
            p3Color(255, 255, 255, 0.42),
            p3Color(255, 255, 255, 0.0)
        ],
        locations: [0.0, 1.0],
        startCenter: CGPoint(x: frontLeftX + 46, y: 512 + prismHalfH - 56),
        startRadius: 0,
        endCenter: CGPoint(x: frontLeftX + 90, y: 512 + prismHalfH - 110),
        endRadius: 240
    )

    // Sharp 92% white bevel rim highlight along the front prism perimeter
    ctx.saveGState()
    ctx.addPath(frontPrismPath)
    ctx.clip()
    ctx.addPath(frontPrismPath)
    ctx.setStrokeColor(p3Color(255, 255, 255, 0.92))
    ctx.setLineWidth(4.4) // inner half = 2.2px crisp razor rim
    ctx.strokePath()
    ctx.restoreGState()
}

print("Generated artwork/ObsidianBase.png, artwork/SmokedPrism.png, artwork/PlatinumPrism.png (1024x1024 Display P3)")
