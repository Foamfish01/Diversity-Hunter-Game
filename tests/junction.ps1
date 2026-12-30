param(
    [Parameter(Mandatory)][string]$Location,
    [Parameter(Mandatory)][string]$Target
)
$ErrorActionPreference = 'Stop'
$parameters = @{
    ItemType = 'Junction'
    Path = $Location
    Target = $Target
}
New-Item @parameters | Out-Null
