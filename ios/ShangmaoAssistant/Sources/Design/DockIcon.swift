import SwiftUI

// Same normalized coordinates as GlassNav.drawIcon, origin at icon center.
struct DockIcon: Shape {
    let index: Int
    func path(in rect: CGRect) -> Path {
        var p = Path()
        let s = min(rect.width,rect.height)/2
        func at(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
            CGPoint(x: rect.midX+s*x,y: rect.midY+s*y)
        }
        func line(_ x: CGFloat,_ y: CGFloat,_ a: CGFloat,_ b: CGFloat) {
            p.move(to:at(x,y))
            p.addLine(to:at(a,b))
        }
        func box(_ x: CGFloat,_ y: CGFloat,_ w: CGFloat,_ h: CGFloat) -> CGRect {
            CGRect(origin:at(x,y),size:CGSize(width:s*w,height:s*h))
        }
        func arch(_ x: CGFloat,_ y: CGFloat,_ h: CGFloat) {
            p.move(to:at(-x,y))
            p.addCurve(to:at(0,y-h),control1:at(-x,y-h*0.5523),control2:at(-x*0.5523,y-h))
            p.addCurve(to:at(x,y),control1:at(x*0.5523,y-h),control2:at(x,y-h*0.5523))
        }
        switch index {
        case 0:
            p.addRoundedRect(in:box(-1,-0.86,2,1.72),cornerSize:CGSize(width:s*0.3,height:s*0.3))
            line(-1,-0.25,1,-0.25)
            line(-0.45,-1.1,-0.45,-0.6)
            line(0.45,-1.1,0.45,-0.6)
        case 1:
            p.addEllipse(in:box(-0.92,-0.92,1.84,1.84))
            line(0,0,0,-0.5)
            line(0,0,0.42,0.2)
        case 2:
            p.addRoundedRect(in:box(-0.86,-0.9,1.72,1.8),cornerSize:CGSize(width:s*0.2,height:s*0.2))
            line(0,-0.9,0,0.9)
            line(-0.55,-0.35,-0.2,-0.35)
            line(0.2,-0.35,0.55,-0.35)
        case 3:
            p.addRoundedRect(in:box(-0.86,-0.55,1.72,1.55),cornerSize:CGSize(width:s*0.28,height:s*0.28))
            arch(0.4,-0.625,0.425)
        default:
            p.addEllipse(in:box(-0.42,-0.84,0.84,0.84))
            arch(0.82,0.8,0.7)
        }
        return p
    }
}
