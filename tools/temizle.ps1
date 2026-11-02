# Eski projelerden kalan, artık hiçbir yerde kullanılmayan dosyaları siler (içleri zaten boştu).
# Liste: D:\berberimapp\SILINECEK_DOSYALAR.txt ve D:\berberim-web\SILINECEK_DOSYALAR.txt
# Kullanım: tools\temizle.bat dosyasına çift tıklayın.

param(
    [string]$AppDir = 'D:\berberimapp',
    [string]$WebDir = 'D:\berberim-web'
)

[Console]::OutputEncoding = [Text.Encoding]::UTF8
$ErrorActionPreference = 'Continue'

$appFiles = @(
    'src\components\BarberCard.tsx',
    'src\components\ServiceCard.tsx',
    'src\components\StarRating.tsx',
    'src\components\ui\Button.tsx',
    'src\components\ui\FeedbackViews.tsx',
    'src\components\ui\TextField.tsx',
    'src\core\jwt.ts',
    'src\core\api\config.ts',
    'src\core\storage\tokenStorage.ts',
    'src\navigation\types.ts',
    'src\services\appointmentService.ts',
    'src\services\hairdresserService.ts',
    'src\services\saloonService.ts',
    'src\viewmodels\useAppointmentsViewModel.ts',
    'src\viewmodels\useAuthViewModel.ts',
    'src\viewmodels\useBarberViewModel.ts',
    'src\viewmodels\useExploreViewModel.ts',
    'src\viewmodels\useFavoritesViewModel.ts',
    'src\viewmodels\useHairdresserAppointmentsViewModel.ts',
    'src\viewmodels\useMapViewModel.ts',
    'src\viewmodels\useProfileViewModel.ts',
    'src\viewmodels\useStatsViewModel.ts',
    'src\views\appointments\AppointmentsScreen.tsx',
    'src\views\appointments\HairdresserAppointmentsScreen.tsx',
    'src\views\explore\BarberScreen.tsx',
    'src\views\explore\ExploreScreen.tsx',
    'src\views\favorites\FavoritesScreen.tsx',
    'src\views\map\MapScreen.tsx',
    'src\views\profile\ProfileScreen.tsx',
    'src\views\stats\StatsScreen.tsx',
    'src\views\onboarding\PhotoSetupScreen.tsx',
    'index.js', 'Gemfile', '.eslintrc.js', '.prettierrc.js', '.watchmanconfig', 'jest.config.js'
)
$appDirs = @('__tests__', 'android', 'ios', '.bundle',
    'src\views\appointments', 'src\views\explore', 'src\views\favorites', 'src\views\map',
    'src\views\profile', 'src\views\stats', 'src\components\ui')
$webFiles = @(
    'src\components\Navbar.tsx',
    'src\components\BookingModal.tsx',
    'src\context\AuthContext.tsx',
    'src\core\auth.ts',
    'src\pages\BarberPage.tsx',
    'src\pages\BarberProfilePage.tsx',
    'src\pages\ExplorePage.tsx',
    'src\pages\FavoritesPage.tsx',
    'src\pages\HairdresserAppointmentsPage.tsx',
    'src\pages\LoginPage.tsx',
    'src\pages\RegisterPage.tsx',
    'src\pages\StatsPage.tsx',
    'src\services\appointmentService.ts',
    'src\services\authService.ts',
    'src\services\hairdresserService.ts',
    'src\services\saloonService.ts',
    'public\icons.svg'
)
$webDirs = @('src\context')

Write-Host ''
Write-Host 'KULLANILMAYAN DOSYALARI TEMIZLEME' -ForegroundColor Yellow
Write-Host "Uygulama: $AppDir" -ForegroundColor Yellow
Write-Host "Web:      $WebDir" -ForegroundColor Yellow
Write-Host 'Sadece listedeki eski dosyalar silinir; bos kalan klasorler de kaldirilir.' -ForegroundColor Yellow
$ans = Read-Host 'Devam edilsin mi? (E/H)'
if ($ans -notmatch '^[eE]') { Write-Host 'Vazgecildi.'; exit 0 }

$n = 0
function Remove-Listed([string]$root, [string[]]$files) {
    foreach ($f in $files) {
        $p = Join-Path $root $f
        if (Test-Path -LiteralPath $p -PathType Leaf) {
            Remove-Item -LiteralPath $p -Force
            Write-Host "  silindi: $f" -ForegroundColor DarkGray
            $script:n++
        }
    }
}
function Remove-EmptyOrOld([string]$root, [string[]]$dirs) {
    foreach ($d in $dirs) {
        $p = Join-Path $root $d
        if (-not (Test-Path -LiteralPath $p -PathType Container)) { continue }
        # Sadece icinde dosya kalmadiysa (ya da eski native klasorlerse) sil
        $left = Get-ChildItem -LiteralPath $p -Recurse -File -ErrorAction SilentlyContinue
        $native = @('android', 'ios', '__tests__', '.bundle') -contains $d
        if (-not $left -or $native) {
            Remove-Item -LiteralPath $p -Recurse -Force
            Write-Host "  klasor silindi: $d" -ForegroundColor DarkGray
            $script:n++
        } else {
            Write-Host "  klasor birakildi (icinde baska dosya var): $d" -ForegroundColor Yellow
        }
    }
}

Remove-Listed $AppDir $appFiles
Remove-EmptyOrOld $AppDir $appDirs
Remove-Listed $WebDir $webFiles
Remove-EmptyOrOld $WebDir $webDirs
foreach ($list in @((Join-Path $AppDir 'SILINECEK_DOSYALAR.txt'), (Join-Path $WebDir 'SILINECEK_DOSYALAR.txt'))) {
    if (Test-Path -LiteralPath $list) { Remove-Item -LiteralPath $list -Force; $n++ }
}

Write-Host ''
Write-Host "TAMAM: $n oge silindi." -ForegroundColor Green
Write-Host 'Kontrol icin: uygulama klasorunde  npx tsc --noEmit   web klasorunde  npm run build' -ForegroundColor White
Read-Host 'Kapatmak icin Enter'
