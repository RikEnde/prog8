%import floats
%import syslib
%zeropage basicsafe
%memtop $5800       ; start of the MODE 4 screen

; Draws a damped sine wave with floating point calculations, for the BBC Micro and the Acorn Electron.

main {
    sub start() {
        acorn.mode(4)
        acorn.move(0, 512)
        acorn.draw(1279, 512)
        acorn.move(0, 512)

        float amplitude = 480.0
        float angle = 0.0
        word x
        for x in 0 to 1272 step 8 {
            acorn.draw(x, 512 + (floats.sin(angle) * amplitude as word))
            angle += floats.PI / 20.0
            amplitude *= 0.98
        }
    }
}
